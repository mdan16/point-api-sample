# ポイントシステムの作り方

ポイント API のサンプル実装に向けた設計資料です。根拠にした文献は [references.md](references.md) にまとめ、本文では `[M1]` のような番号で参照します。番号のない設計判断は、文献を踏まえた本資料の提案です。

## 1. 結論

ポイントシステムは「残高を足し引きする機能」ではなく、**有効期限を持つ価値の台帳**として作ります。要点は次の 5 つです。

1. **残高を直接書き換えず、移動を追記する。** 残高は明細の合計から導く。
2. **すべての移動を複式で記録する。** 1 つの移動の合計は必ず 0 になる。
3. **付与ごとに「ロット」を作り、期限の近いものから使う。**
4. **利用は「予約 → 確定 / 解放」の 2 段階にする。**
5. **再送と同時実行で壊れないことを、DB の制約とロックで保証する。**

### 前提

| 項目 | サンプルでの前提 |
|---|---|
| ポイントの種類 | 自社が無償で付与し、自社サービスだけで使う |
| 単位 | 整数。1 ポイント = 1 円の値引き |
| 有効期限 | 付与ごとに固定。利用しても延びない |
| DB | PostgreSQL 1 台。台帳の更新は 1 つの DB トランザクションで完結する |
| 対象外 | 有償ポイント、ユーザー間の譲渡、他社ポイントとの交換、会員ランク |

### 全体像

```mermaid
flowchart LR
    Order[注文サービス] -->|予約・確定・解放・返還| API
    Campaign[キャンペーン<br/>付与額を決める] -->|付与| API
    App[会員アプリ] -->|残高・履歴の照会| API
    Batch[失効バッチ] -->|失効| Core
    subgraph Point[ポイントシステム]
        API[ポイント API<br/>認証・冪等性] --> Core[台帳ロジック<br/>ロット引当・記帳]
        Core --> DB[(PostgreSQL)]
    end
    DB --> Recon[日次の整合性検査]
    DB --> Finance[会計・未使用残高の集計]
```

「何ポイント付けるか」は台帳の外に置きます。還元率や上限は頻繁に変わりますが、台帳の規則は変わらないためです。メルカードの還元機能でも、還元率はキャンペーン側のサービスが持っています [P5]。

## 2. なぜ台帳が必要か

| 方式 | 記録するもの | 問題 |
|---|---|---|
| 残高カラムのみ | `balance = 70` | なぜ 70 なのか説明できず、ずれの原因も追えない [L5] |
| 単式の履歴 | `+100`, `-30` | 履歴は残るが、記録の誤りを防ぐ制約がない [L5] |
| **複式の台帳** | どこからどこへ動いたか | 記録は増えるが、合計 0 の検査で片側だけの記録を検出できる [L2][L5] |

Fowler は、記帳がすべてプログラムによるものでログから追跡できるなら、複式は必須ではないとも述べています [L2]。それでも本サンプルで採用するのは、発行・利用・失効の総額が同じ台帳から出せ、会計や法令の集計に直接使えるからです。

なお、複式でも「取引そのものの記録漏れ」や「二重記録」は防げません [L5]。これは冪等性（6 章）と注文データとの突合（9 章）で補います。

## 3. ポイントの動きを 5 つの勘定で表す

```mermaid
flowchart LR
    ISSUED([ISSUED<br/>発行元])
    AVAILABLE[AVAILABLE<br/>利用可能]
    RESERVED[RESERVED<br/>予約中]
    REDEEMED([REDEEMED<br/>利用済み])
    EXPIRED([EXPIRED<br/>失効済み])

    ISSUED -->|付与 GRANT| AVAILABLE
    AVAILABLE -->|予約 RESERVE| RESERVED
    RESERVED -->|確定 CAPTURE| REDEEMED
    RESERVED -->|解放 RELEASE| AVAILABLE
    REDEEMED -->|返還 REFUND| AVAILABLE
    AVAILABLE -->|失効 EXPIRE| EXPIRED
    AVAILABLE -->|付与取消 GRANT_CANCEL| ISSUED
```

四角がユーザーの持ち分、丸がシステム側の相手勘定です。矢印の元を `-`、先を `+` で記録します。`ISSUED` は常に 0 以下になり、その絶対値が純発行額です。

### 記帳例

ロット A（100pt、1/31 まで）とロット B（200pt、3/31 まで）を付与し、150pt を使い、うち 30pt を返還し、残りが失効するまでの例です。

| # | 取引 | ロット | 元 | 先 | 移動額 | 取引後の利用可能 | 取引後の予約中 |
|---|---|---|---|---|---:|---:|---:|
| 1 | GRANT | A | ISSUED | AVAILABLE | 100 | 100 | 0 |
| 2 | GRANT | B | ISSUED | AVAILABLE | 200 | 300 | 0 |
| 3 | RESERVE | A | AVAILABLE | RESERVED | 100 | | |
| 3 | RESERVE | B | AVAILABLE | RESERVED | 50 | 150 | 150 |
| 4 | CAPTURE | A | RESERVED | REDEEMED | 100 | | |
| 4 | CAPTURE | B | RESERVED | REDEEMED | 50 | 150 | 0 |
| 5 | REFUND | B | REDEEMED | AVAILABLE | 30 | 180 | 0 |
| 6 | EXPIRE | B | AVAILABLE | EXPIRED | 180 | 0 | 0 |

最終残高は `ISSUED -300`、`REDEEMED +120`、`EXPIRED +180`、ユーザー側 0 で、合計は 0 です。

> **符号について**: 本資料は「符号付き整数で合計 0」とします。Fowler [L2] と Square [L6] も符号付きです。一方 Modern Treasury は、借方・貸方を分けて持つ方式を推しています [L4]。勘定が 5 つに固定された本サンプルでは、符号付きの方が単純です。

## 4. データモデル

```mermaid
erDiagram
    wallets ||--o{ lots : "保有する"
    wallets ||--o{ reservations : "予約する"
    wallets ||--o{ transactions : "発生する"
    transactions ||--|{ entries : "2行以上"
    lots ||--|{ entries : "増減する"
    transactions |o--o{ transactions : "元取引を参照"
    transactions ||--o| reservations : "予約取引"

    wallets {
        text user_id PK "ロックの単位"
    }
    lots {
        bigint id PK
        text user_id FK
        bigint granted "付与額 不変"
        bigint available "キャッシュ"
        bigint reserved "キャッシュ"
        timestamptz expires_at "この時刻から無効"
        text source_type
        text source_id "二重付与の防止"
    }
    transactions {
        bigint id PK
        text user_id FK
        text type
        bigint related_transaction_id FK
        timestamptz created_at
    }
    entries {
        bigint id PK
        bigint transaction_id FK
        bigint lot_id FK
        text account "5つの勘定"
        bigint amount "符号付き"
    }
    reservations {
        uuid id PK
        text user_id FK
        bigint reserve_transaction_id FK
        bigint amount
        text status
        timestamptz expires_at
    }
    idempotency_keys {
        text client_id PK
        text key PK
        text request_hash
        int response_status
        jsonb response_body
    }
```

| 区分 | テーブル | 更新 |
|---|---|---|
| 正本 | `transactions`, `entries` | 追記のみ |
| 導出値 | `lots.available`, `lots.reserved` | 記帳と同じ DB トランザクションで更新。`entries` から再計算できる |
| 業務の状態 | `reservations` | 状態を更新する。金額の根拠は台帳側にある |

変更できる業務データと不変の台帳を分ける考え方は [L7] によります。

**設計のポイント**

- **全明細に `lot_id` を付ける。** ロットごとに「何から何へ動いたか」が揃うので、「どの付与分を使ったか」を記録する別テーブルが不要になります。ポイント特化の 3 記事 [P1][P2][P3] は、いずれも付与と利用を結ぶ中間テーブルを置いています。本設計では `entries` がその役割も兼ねます。
- **システム側の残高は保存しない。** `ISSUED` などの合計行を持つと、全ユーザーの書き込みが 1 行に集中します。Modern Treasury でも、残高キャッシュ行への集中で書き込みの遅延が急増しています [L3]。集計は `entries` から行います。
- **`wallets` に残高を持たせない。** ユーザーの残高は有効なロットの合計で求めます。期限を過ぎた瞬間に正しい値になるためです。

<details>
<summary>DDL（PostgreSQL）</summary>

> 実物は [V1__create_point_ledger.sql](../src/main/resources/db/migration/V1__create_point_ledger.sql) です。制約とトリガーの動作は `LedgerSchemaTest` で確認しています。

```sql
CREATE TABLE wallets (
  user_id    text PRIMARY KEY,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE lots (
  id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id     text        NOT NULL REFERENCES wallets,
  granted     bigint      NOT NULL CHECK (granted > 0),
  available   bigint      NOT NULL DEFAULT 0 CHECK (available >= 0),
  reserved    bigint      NOT NULL DEFAULT 0 CHECK (reserved >= 0),
  expires_at  timestamptz NOT NULL,
  source_type text        NOT NULL,
  source_id   text        NOT NULL,
  created_at  timestamptz NOT NULL DEFAULT now(),
  CHECK (available + reserved <= granted),
  UNIQUE (source_type, source_id)
);
CREATE INDEX lots_remaining ON lots (user_id, expires_at, id) WHERE available > 0 OR reserved > 0;
CREATE INDEX lots_expiry ON lots (expires_at) WHERE available > 0;

CREATE TABLE transactions (
  id                     bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id                text NOT NULL REFERENCES wallets,
  type                   text NOT NULL CHECK (type IN
    ('GRANT','GRANT_CANCEL','RESERVE','CAPTURE','RELEASE','REFUND','EXPIRE')),
  related_transaction_id bigint REFERENCES transactions,
  created_at             timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX transactions_history ON transactions (user_id, id DESC);
CREATE INDEX transactions_related ON transactions (related_transaction_id);

CREATE TABLE entries (
  id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  transaction_id bigint NOT NULL REFERENCES transactions,
  lot_id         bigint NOT NULL REFERENCES lots,
  account        text   NOT NULL CHECK (account IN
    ('ISSUED','AVAILABLE','RESERVED','REDEEMED','EXPIRED')),
  amount         bigint NOT NULL CHECK (amount <> 0)
);
CREATE INDEX entries_tx  ON entries (transaction_id);
CREATE INDEX entries_lot ON entries (lot_id, account);

CREATE TABLE reservations (
  id                     uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id                text   NOT NULL REFERENCES wallets,
  reserve_transaction_id bigint NOT NULL UNIQUE REFERENCES transactions,
  amount                 bigint NOT NULL CHECK (amount > 0),
  status                 text   NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','CAPTURED','RELEASED')),
  expires_at             timestamptz NOT NULL
);
CREATE INDEX reservations_timeout ON reservations (expires_at) WHERE status = 'ACTIVE';

CREATE TABLE idempotency_keys (
  client_id       text NOT NULL,
  key             text NOT NULL,
  request_hash    text NOT NULL,
  response_status int,
  response_body   jsonb,
  created_at      timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (client_id, key)
);

-- 取引×ロットごとの合計が 0 であることを、コミット時に検査する
CREATE FUNCTION assert_balanced() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF (SELECT sum(amount) FROM entries
       WHERE transaction_id = NEW.transaction_id AND lot_id = NEW.lot_id) <> 0 THEN
    RAISE EXCEPTION 'unbalanced transaction %', NEW.transaction_id;
  END IF;
  RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER entries_balanced AFTER INSERT ON entries
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_balanced();

-- 台帳は追記のみ
CREATE FUNCTION reject_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION '% is append-only', TG_TABLE_NAME; END $$;
CREATE TRIGGER entries_append_only BEFORE UPDATE OR DELETE ON entries
  FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER transactions_append_only BEFORE UPDATE OR DELETE ON transactions
  FOR EACH ROW EXECUTE FUNCTION reject_change();
```

</details>

## 5. ポイントを使う

### 5.1 期限の近いロットから引き当てる

古い順（FIFO）ではなく、**期限の近い順（FEFO）**にします。期間限定ポイントのように、後から付与されても先に切れるものがあるためです [P1]。

```mermaid
flowchart LR
    Req[150pt 使いたい] --> A
    subgraph Lots[有効なロットを expires_at, id の順に並べる]
        A[ロット A<br/>1/31 まで<br/>残 100] -->|まだ 50 足りない| B[ロット B<br/>3/31 まで<br/>残 200]
    end
    A -->|100 引き当て| R[予約 150pt]
    B -->|50 引き当て| R
```

合計が足りなければ、何も記帳せずに残高不足を返します。

### 5.2 予約してから確定する

決済は失敗することがあります。先にポイントを確保し、結果に応じて確定か解放をします。TigerBeetle の Two-Phase Transfer と同じ考え方です [L8]。

```mermaid
sequenceDiagram
    autonumber
    participant O as 注文サービス
    participant P as ポイント API
    participant D as PostgreSQL
    participant C as カード決済

    O->>P: 予約 150pt（Idempotency-Key 付き）
    P->>D: ウォレットをロックし、ロットを引き当てて記帳
    P-->>O: 201 reservation_id
    O->>C: 残額を決済
    alt 決済成功
        O->>P: 確定 capture
        P->>D: RESERVED から REDEEMED へ
        P-->>O: 200
    else 決済失敗
        O->>P: 解放 release
        P->>D: RESERVED から AVAILABLE へ
        P-->>O: 200
    end
    Note over O,P: 応答がなければ、同じ Idempotency-Key で再送する
```

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: 予約
    ACTIVE --> CAPTURED: 確定
    ACTIVE --> RELEASED: 解放
    ACTIVE --> RELEASED: 予約の期限切れ
    CAPTURED --> [*]
    RELEASED --> [*]
```

- 予約には短い期限（例: 30 分）を付け、過ぎたら自動で解放します。呼び出し元の障害でポイントが塩漬けになるのを防ぐためです。
- 予約額より少なく確定した場合は、残りを同じ DB トランザクションで解放します。
- **予約が自動解放された後に決済が成功する**と、確定は失敗します。注文側は「決済の前に予約の残り時間を確認する」「確定に失敗したら決済を取り消す」などの補償処理を持つ必要があります。
- 予約中にロットの期限が来ても、確定は認めます。有効なうちに確保したポイントだからです。解放された場合は利用可能に戻りますが、期限切れなので使えず、次の失効処理で落ちます。

## 6. 二重処理を防ぐ

守るべき対象は 3 つあり、対策は別々です。

| 起きること | 対策 | 仕組み |
|---|---|---|
| 同じリクエストの再送 | `Idempotency-Key` | `UNIQUE (client_id, key)` |
| 同じ注文への二重付与（キーは別） | 付与元の一意性 | `UNIQUE (source_type, source_id)` |
| 同じ残高への同時利用 | ウォレットの行ロック | `SELECT ... FOR UPDATE` |

### 6.1 再送

```mermaid
flowchart TD
    A[リクエスト受信] --> B[トランザクション開始<br/>キーを INSERT ON CONFLICT DO NOTHING]
    B --> C{挿入できたか}
    C -->|はい| D[台帳を更新]
    D --> E[レスポンスを保存して COMMIT] --> F[結果を返す]
    C -->|いいえ・処理済み| G{request_hash が一致するか}
    G -->|一致| H[保存済みのレスポンスを返す]
    G -->|不一致| I[409 を返す]
```

- キーの保存と記帳を**同じ DB トランザクション**に入れます。「記帳したのにキーがない」状態が起きません。
- 同じキーが同時に届くと、後の `INSERT` は先のコミットを待ってから競合と判定されます。
- 残高不足などでロールバックした場合、キーも残りません。再送時は改めて判定します。
- 外部 API をこのトランザクションの中で呼んではいけません。呼ぶ必要が出たら、処理を段階に分ける方式 [L9] を検討します。
- キーは一定期間で削除できます（Brandur の例は約 72 時間 [L9]）。付与元の一意制約はその後も残るので、遅れて再送されても二重付与にはなりません。

### 6.2 同時利用

残高 100pt のユーザーが、2 つの端末から同時に 80pt を使う例です。

```mermaid
sequenceDiagram
    participant A as 端末 A の処理
    participant D as PostgreSQL
    participant B as 端末 B の処理
    A->>D: ウォレットを FOR UPDATE
    B->>D: ウォレットを FOR UPDATE
    Note over B,D: A の完了を待つ
    A->>D: 残高 100 を確認し、80 を予約
    A->>D: COMMIT
    D-->>B: ロック取得
    B->>D: ロットを読み直す。残高 20
    B->>D: ROLLBACK（残高不足）
```

- 残高は**ロックを取った後に読みます**。先に読んだ値で判定すると二重利用になります。分離レベルは PostgreSQL 既定の READ COMMITTED を前提とします。
- 付与・返還・失効も含め、台帳を更新する処理はすべて最初にウォレットをロックします。ロックの順序が揃い、デッドロックを避けられます。
- `CHECK (available >= 0)` は、実装に誤りがあったときの最後の砦です。
- 同じユーザーへの処理は直列になります。[P1] の計測では、単一ユーザーに 50 接続を集中させると 323 TPS でした。個人の利用なら通常は問題になりませんが、法人の共有ウォレットを作るなら再検討が必要です。

## 7. 失効させる

「使えなくする」と「失効を記帳する」を分けます。

```mermaid
flowchart LR
    T[期限到来] --> Q[照会・引当の条件で除外<br/>expires_at > now]
    T -.->|後から| B[失効バッチ]
    Q --> U[ユーザーは即座に使えない]
    B --> E[AVAILABLE から EXPIRED へ記帳]
    E --> F[失効額の会計・履歴表示に使う]
```

- 利用可否は `expires_at > now()` だけで決まります。**バッチが遅れても、期限切れのポイントは使えません。**
- バッチはユーザーごとに小さなトランザクションで処理し、途中で止まっても再実行できるようにします。`available > 0` のロットだけが対象なので、再実行しても二重に失効しません。
- `expires_at` は「この時刻から無効」と定義します。「2027 年 1 月 31 日まで有効」なら `2027-02-01T00:00:00+09:00` です。境界の定義が混在すると 1 日ずれます。

| 方式 | 長所 | 短所 |
|---|---|---|
| **付与ごとの固定期限**（採用） | 付与時に期限が確定し、個別に説明できる | ロット管理が必要 |
| 最終利用から N か月で全額失効 [P4] | 残高 1 つで管理でき単純 | 期限が延び続ける。有償ポイントでは 10.1 の適用除外に影響する |

[P1] と [P3] は、失効を記帳せず計算で導きます。バッチが不要になる一方、失効が台帳の履歴に現れません。本サンプルは、履歴と会計集計を台帳だけで完結させるため記帳します。

## 8. 取り消す・訂正する

過去の明細は変更せず、新しい取引を追記します。Fowler は訂正方法を 3 つに整理しています [L1]。

| 方法 | 内容 | 本サンプル |
|---|---|---|
| 置換 | 誤った記録を消して作り直す | 履歴が消えるため使わない |
| **反対仕訳** | 逆向きの取引を追記する | 採用。`REFUND` / `GRANT_CANCEL` |
| 差額調整 | 差額だけを追記する | 部分返還はこれに近い形になる |

### 利用の返還

元の `CAPTURE` を `related_transaction_id` で参照し、**消費したロットへ、消費と逆の順に戻します**（期限の遠いロットから戻るので、ユーザーに有利です）。ロットごとに「利用額 − 返還済み額」を上限とし、返しすぎを防ぎます。

```mermaid
flowchart TD
    S[返還の依頼] --> L[ウォレットをロック]
    L --> C{返還額 ≦ 利用額 − 返還済み額}
    C -->|いいえ| X[409 を返す]
    C -->|はい| R[元のロットへ戻す]
    R --> E{ロットは期限切れか}
    E -->|いいえ| OK[そのまま使える]
    E -->|はい| P[使えず、次のバッチで失効<br/>救済するなら新しいロットを付与]
```

### 付与の取り消し

注文が返品され、付与済みのポイントを取り消したいのに、すでに使われている場合があります。本サンプルでは**残っている分だけ取り消し、不足額をレスポンスで返します**。不足分を返金額から差し引くかどうかは注文側が決めます。残高をマイナスにする方式は、ロットの制約と利用画面の両方が複雑になるため採りません。

返品期間が終わるまで付与分を使えない「仮付与」にすると、この問題自体を減らせます [P4]。

## 9. 台帳が正しいことを確かめる

常に成り立つべき条件を SQL にし、日次で実行します。**結果が 0 行なら正常**です。

```sql
-- 1. 取引×ロットごとの合計は 0
SELECT transaction_id, lot_id, sum(amount)
  FROM entries GROUP BY transaction_id, lot_id HAVING sum(amount) <> 0;

-- 2. ロットのキャッシュは台帳と一致する
SELECT l.id
  FROM lots l LEFT JOIN entries e ON e.lot_id = l.id
 GROUP BY l.id, l.available, l.reserved
HAVING l.available <> coalesce(sum(CASE WHEN e.account = 'AVAILABLE' THEN e.amount END), 0)
    OR l.reserved  <> coalesce(sum(CASE WHEN e.account = 'RESERVED'  THEN e.amount END), 0);

-- 3. 予約中の額は、有効な予約の合計と一致する
SELECT w.user_id
  FROM wallets w
 WHERE (SELECT coalesce(sum(reserved), 0) FROM lots l WHERE l.user_id = w.user_id)
    <> (SELECT coalesce(sum(amount), 0) FROM reservations r
         WHERE r.user_id = w.user_id AND r.status = 'ACTIVE');
```

これで検出できるのは台帳内部の矛盾だけです。付与漏れなどを見つけるには、注文データと `lots.source_id` の突合が別に必要です。

不一致が見つかっても自動で上書きせず、原因を調べます。台帳が正しければキャッシュを再計算し、台帳が誤っていれば訂正取引を追記します。

## 10. 法令と会計

> この章は設計に影響する論点の整理で、法的・会計的な助言ではありません。公開前に専門家へ確認してください。

### 10.1 資金決済法

```mermaid
flowchart TD
    A{利用者から対価を得て<br/>発行するか} -->|無償のみ| N[前払式支払手段に該当しない]
    A -->|有償、または混在| B{有効期限は<br/>発行日から 6 か月内か}
    B -->|はい| M[適用除外]
    B -->|いいえ| C{自社だけで使えるか}
    C -->|自社のみ| D[自家型<br/>基準日の未使用残高が<br/>1,000 万円を超えたら届出]
    C -->|他社でも使える| E[第三者型<br/>事前の登録が必要]
    D --> F[未使用残高の 2 分の 1 以上を供託等で保全]
    E --> F
```

- 基準日は 3 月末と 9 月末です。供託等が必要なのは、基準日の未使用残高が 1,000 万円を超えた場合です [R1]。
- 無償分と有償分が混在する場合、「利用者が明確に区別できる表示」と「帳簿上の区分管理」の両方がなければ、無償分も未使用残高に計上します [R2]。
- 「最終利用日から 6 か月」のように延長される期限は、適用除外になりません [R2]。
- 無償のみのポイントが該当しない点は、業界団体の FAQ [R3] によります。原文を開けず検索結果の抜粋で確認したため、**実装前に原文の確認が必要**です。

**設計への影響**: 本サンプルは無償のみですが、将来有償ポイントを足すなら `lots` に `kind`（`PAID` / `FREE`）を追加します。全明細がロットに紐づくので、発行額・回収額・未使用残高を種類別に集計できます。

### 10.2 会計

購入に伴って付与し、重要な権利と認められるポイントは、売上の一部を**契約負債**として繰り延べ、利用または失効に応じて収益にします [R4][R5]。

例: 10,000 円の販売で 1,000 ポイントを付与（すべて使われると仮定）[R4]

| 借方 | 金額 | 貸方 | 金額 |
|---|---:|---|---:|
| 現金 | 10,000 | 売上 | 9,090 |
| | | 契約負債 | 910 |

910 は 10,000 × 1,000 ÷ 11,000 を、資料に合わせて端数処理した値です。

- **ポイント数と負債の円額は一致しません。** 失効の見込みでも変わります。台帳はポイント数だけを扱い、円換算は会計側で行います。
- 失効率の見積もりには過去の実績が要ります [R5]。付与時期ごとの発行・利用・失効を `lots` と `entries` から集計できるようにしておきます。
- 法人税で前受けとして扱う要件には、発行年度ごとの区分管理が含まれます [R4]。これもロットの付与日で区分できます。

## 11. API

| 操作 | エンドポイント | 主なエラー |
|---|---|---|
| 付与 | `POST /v1/users/{userId}/grants` | 409 同じ付与元で内容が違う |
| 付与取消 | `POST /v1/grants/{grantId}/cancel` | 404 |
| 予約 | `POST /v1/users/{userId}/reservations` | 422 残高不足 |
| 確定 | `POST /v1/reservations/{id}/capture` | 409 解放済み |
| 解放 | `POST /v1/reservations/{id}/release` | 409 確定済み |
| 返還 | `POST /v1/transactions/{id}/refunds` | 409 返還可能額を超過 |
| 残高 | `GET /v1/users/{userId}/balance` | |
| 履歴 | `GET /v1/users/{userId}/transactions?cursor=` | |

- 更新系はすべて `Idempotency-Key` ヘッダーを必須にします。
- 金額は正の整数だけを受け付けます。向きは操作の種類で決まります。
- 残高には、期限ごとの内訳（`expiring`）を期限の近い順で含めます。

```json
{
  "available": 180,
  "reserved": 0,
  "expiring": [{ "amount": 180, "expiresAt": "2027-04-01T00:00:00+09:00" }]
}
```

## 12. 作る順番

```mermaid
flowchart LR
    S1[1 台帳の土台<br/>DDL・記帳・整合性検査] --> S2[2 付与と残高照会<br/>冪等性]
    S2 --> S3[3 予約・確定・解放<br/>FEFO・ロック]
    S3 --> S4[4 失効と<br/>予約の期限切れ]
    S4 --> S5[5 返還と付与取消]
```

9 章の整合性検査を最初に作り、以降のすべてのテストの最後で実行します。特に次のテストは早めに用意します。

- 同じ `Idempotency-Key` を並列に送っても、記帳は 1 回だけ
- 同じユーザーに並列で予約しても、合計が残高を超えない
- ランダムな操作列を流しても、9 章の検査がすべて 0 行

### 最初から作らなくてよいもの

| 機能 | 検討する目安 |
|---|---|
| 残高の別キャッシュ | 有効なロットの合計が実測で遅くなったとき |
| 非同期記帳・シャーディング | 1 台の DB で書き込みが追いつかないとき [L3] |
| イベント配信 | 他システムがポイントの変化を必要とするとき |

## 13. 実装前に決めること

| 論点 | 本資料の推奨 |
|---|---|
| 有効期限の長さ | 付与ごとに 1 年、日本時間の日末 |
| 予約の期限 | 30 分 |
| 期限切れロットへの返還 | 元のロットに戻す。自社都合の取り消しだけ、新しいロットで救済する |
| 使用済みの付与を取り消すとき | 残っている分だけ取り消し、不足額を返す |
| 仮付与 | 最初は入れない。返品が多い商材なら追加する |

## 14. サンプル実装との対応

Java / Spring Boot の実装が [src/](../src/main/java/com/example/point) にあります。コードのコメントには、対応する章を「設計資料 6.2」の形で書いています。

```mermaid
flowchart LR
    subgraph Controller[Controller 層]
        C[HTTP の入口<br/>MaintenanceScheduler]
    end
    subgraph Service[Service 層]
        U[ユースケース<br/>DB トランザクションとロック] --> D[domain<br/>純粋な業務規則]
        U --> P[repository<br/>インターフェース]
    end
    subgraph Infrastructure[Infrastructure 層]
        J[Jdbc*Repository]
    end
    C --> U
    J -.->|実装する| P
    J --> DB[(PostgreSQL)]
```

Service 層は HTTP も JDBC も知りません。この依存の向きは `ArchitectureTest` で検査しています。

| 章 | 主なクラス | 仕様テスト |
|---|---|---|
| 3 勘定と記帳 | `TransactionType`, `Posting`, `Ledger` | `PostingTest`, `LedgerScenarioTest` |
| 4 データモデル | `Lot`, `Balance` | `LedgerSchemaTest`, `GrantServiceTest` |
| 5.1 引当 | `FefoAllocator`, `LotMovements` | `FefoAllocatorTest`, `LotMovementsTest` |
| 5.2 予約と確定 | `Reservation`, `ReservationService` | `ReservationTest`, `ReservationServiceTest` |
| 6.1 再送 | `IdempotencyService`, `IdempotentResponder` | `IdempotencyServiceTest`, `ConcurrencyTest` |
| 6.2 同時利用 | `WalletRepository#lock` | `ConcurrencyTest` |
| 7 失効 | `ExpiryPolicy`, `ExpirationBatchService`, `LotExpirationService` | `ExpiryPolicyTest`, `ExpirationBatchServiceTest` |
| 8 返還と付与取消 | `RefundService`, `GrantService#cancel` | `RefundServiceTest`, `GrantCancellationTest` |
| 9 整合性検査 | `IntegrityCheckService` | 結合テストの最後に毎回実行 |
| 11 API | 各 `*Controller`, `ApiExceptionHandler` | `PointApiTest` |

10 章（法令と会計）は集計機能を含めて実装していません。

## 15. 実装して分かったこと

### 設計どおりで効果があったこと

- **移動の向きを `TransactionType` だけに持たせると、符号の誤りが起きない。** 呼び出し側は「どのロットを何ポイント」だけを渡し、明細は必ず 2 行 1 組で作られます。
- **引当・部分確定・返還は同じ操作だった。** どれも「並べたロットの先頭から指定額を取る」で、違いは並べ方だけです。端数の計算は `LotMovements` に集約できました。
- **DB の制約は実際に最後の砦になる。** 試しに `FOR UPDATE` を外すと、並列テストで残高が壊れる前に制約違反で止まりました。ただし利用者には想定外のエラーに見えるので、ロックの代わりにはなりません。

### 設計資料で決まっていなかったこと

| 論点 | 実装での判断 |
|---|---|
| 予約の期限が過ぎたが、自動解放がまだのとき | 時刻で判定し、確定を拒否する。処理の遅れで結果が変わらないようにするため |
| 付与取消のとき、予約中の分をどう扱うか | 不足額に含める。その予約が後で解放されると残高に戻るため、**もう一度取り消す必要がある** |
| 有効期限を省略した付与の再送 | 期限は比較しない。受付時刻から計算するので、日をまたぐと別の内容に見えてしまう |
| ロットが期限切れの付与を取り消すとき | 失効の記帳前なら取り消せる。記帳後は対象が残っていない |

### 見落としやすいこと

- **索引の条件は、実際の検索条件に合わせる。** 当初の `WHERE available > 0` の部分索引は、予約中の額も読む残高照会では使えません。`available > 0 OR reserved > 0` に直しました。
- **JSON の `1.5` が、既定では `1` に切り捨てられて受理された。** 金額を扱う API では明示的に拒否する設定が必要です。
- **`jsonb` に保存したレスポンスは、項目の順序と空白が変わる。** 内容は同じですが、バイト単位で一致させたいなら `text` で保存します。
- **追記のみのトリガーは `TRUNCATE` を防がない。** 行単位のトリガーだからです。本番ではアプリの DB ユーザーから権限も外します。
- **最初に取るロックは、正確には冪等キー、次がウォレットになる。** すべての更新 API で順序が同じなので、デッドロックにはなりません。
