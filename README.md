# point-api-sample

ポイント API のサンプル実装です。有効期限を持つポイントを、複式の台帳で管理します。

- [ポイントシステムの作り方](docs/point-system-design.md): 設計資料。14 章にコードとの対応、15 章に実装で得た知見があります
- [参考文献](docs/references.md)

## 動かす

必要なものは JDK 21 以上と Maven です。PostgreSQL はテスト用の組み込み版が自動で起動するので、Docker は不要です。

テスト:

```bash
mvn test
```

組み込み PostgreSQL 付きで起動（終了するとデータは消えます）:

```bash
mvn spring-boot:test-run
```

付与と残高照会:

```bash
curl -X POST localhost:8080/v1/users/user-1/grants -H 'X-Client-Id: order-service' -H 'Idempotency-Key: grant-1' -H 'Content-Type: application/json' -d '{"amount": 200, "sourceType": "ORDER", "sourceId": "order-1"}'
```

```bash
curl localhost:8080/v1/users/user-1/balance
```

既存の PostgreSQL を使う場合は、`POINT_DB_URL`、`POINT_DB_USER`、`POINT_DB_PASSWORD` を設定して `mvn spring-boot:run` で起動します。

## アーキテクチャ

Controller・Service・Infrastructure の 3 層です。矢印は依存の向きで、Controller も Infrastructure も Service に依存します。Service は HTTP も JDBC も知りません。

### 呼び出しの流れ

```mermaid
flowchart LR
    Client([注文サービス<br/>会員アプリ])
    Clock([定期実行])

    subgraph Controller[Controller 層]
        GC[GrantController]
        RC[ReservationController]
        FC[RefundController]
        WC[WalletController]
        IR[IdempotentResponder]
        MS[MaintenanceScheduler]
    end

    subgraph Service[Service 層]
        GS[GrantService]
        RS[ReservationService]
        FS[RefundService]
        WQ[WalletQueryService]
        IS[IdempotencyService]
        EB[ExpirationBatchService]
        LE[LotExpirationService]
        IC[IntegrityCheckService]
        LG[[Ledger]]
        RP{{repository<br/>インターフェース}}
    end

    subgraph Infrastructure[Infrastructure 層]
        JD[Jdbc*Repository]
    end

    DB[(PostgreSQL)]

    Client --> GC & RC & FC & WC
    Clock --> MS
    GC & RC & FC --> IR
    IR --> IS
    GC --> GS
    RC --> RS
    FC --> FS
    WC --> WQ
    MS --> EB & IS & IC
    EB --> RS & LE
    GS & RS & FS & LE --> LG
    LG --> RP
    JD -.->|実装| RP
    JD --> DB
```

Service から repository への線は、記帳の入口である `Ledger` の分だけを描いています。残りは次の表のとおりです。

| クラス | 責務 | 使う repository |
|---|---|---|
| `GrantService` | 付与と付与取消 | Wallet, Lot, Ledger |
| `ReservationService` | 予約・確定・解放 | Wallet, Lot, Ledger, Reservation |
| `RefundService` | 利用の返還 | Wallet, Ledger |
| `LotExpirationService` | 1 ユーザー分の失効の記帳 | Wallet, Lot |
| `ExpirationBatchService` | 期限切れの予約とロットを探し、1 件ずつ処理を任せる | Reservation, Lot |
| `WalletQueryService` | 残高と履歴の照会 | Lot, Ledger |
| `IdempotencyService` | 再送を 1 回の処理にまとめる | Idempotency |
| `IntegrityCheckService` | 台帳の整合性検査 | Integrity |
| `Ledger` | 台帳への追記とキャッシュ更新を必ず組で行う | Ledger, Lot |

`Wallet` は `WalletRepository` の略で、実装は `JdbcWalletRepository` です。ほかも同じ規則です。`WalletRepository` は残高を持たず、ユーザー単位のロックだけを担います。

### 業務規則のクラス（`service.domain`）

```mermaid
classDiagram
    direction LR
    class Posting {
        台帳に追記する1つの取引
        entries()
    }
    class TransactionType {
        <<enumeration>>
        取引の種類と移動の向き
        from()
        to()
    }
    class Account {
        <<enumeration>>
        5つの勘定
    }
    class Entry {
        明細1行 符号付き
    }
    class LotMovements {
        ロットごとの移動量の並び
        take()
        drop()
        minus()
        reversed()
    }
    class FefoAllocator {
        期限の近い順に引き当てる
        allocate()
    }
    class Lot {
        1回の付与で生まれた分
        isUsableAt()
        isExpiredAt()
    }
    class Balance {
        ロットから求めた残高
        of()
    }
    class ExpiryPolicy {
        有効期限の決め方
        expiresAt()
    }
    class Reservation {
        予約と状態遷移
        capture()
        release()
    }
    class ReservationStatus {
        <<enumeration>>
    }

    Posting --> TransactionType
    Posting --> LotMovements
    Posting ..> Entry : 2行1組で作る
    TransactionType --> Account
    Entry --> Account
    FefoAllocator ..> Lot : 読む
    FefoAllocator ..> LotMovements : 作る
    Balance ..> Lot : 集計する
    Reservation --> ReservationStatus
```

ほぼすべてのクラスが使う `Points`（0 以上の整数）は、図では省略しています。業務規則に反すると `PointException` を投げ、`ApiExceptionHandler` が HTTP のエラーに変換します。

依存の向きは `ArchitectureTest` で自動検査しています。台帳の仕組みやデータモデルの図は[設計資料](docs/point-system-design.md)にあります。

### パッケージ

| パッケージ | 責務 |
|---|---|
| `controller` | HTTP と時刻を起点にした入口。HTTP ステータスと JSON への変換 |
| `service` | ユースケース。DB トランザクションとロックの範囲を決める |
| `service.domain` | 業務規則。フレームワークにも DB にも依存しない |
| `service.repository` | Service が必要とする永続化のインターフェース |
| `infrastructure` | その JDBC による実装 |
| `config` | 設定値の読み込みと組み立て |

認証は実装していません。`X-Client-Id` は自己申告なので、このまま公開しないでください。
