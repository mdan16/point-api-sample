# 参考文献

[ポイントシステムの作り方](point-system-design.md) の根拠にした資料です。確認日は 2026-12-27 です。★ は当初のリストにあったもの、それ以外は追加で見つけたものです。

**最初に読むなら**: [P1]（期限付きポイントの具体的な設計と計測）→ [L4]（残高の考え方）→ [L9]（冪等性の実装）

## 台帳

| 番号 | 資料 | 参考になる点 |
|---|---|---|
| L1 ★ | [Patterns for Accounting](https://martinfowler.com/eaaDev/AccountingNarrative.html)（Martin Fowler） | 残高は明細の合計。訂正の 3 方式（置換・反対仕訳・差額調整） |
| L2 ★ | [Accounting Patterns (PDF)](https://martinfowler.com/apsupp/accounting.pdf)（Martin Fowler） | Account、Accounting Transaction、Posting Rule。複式を使わなくてよい条件も書かれている。p.2、41、44、47 を確認 |
| L3 ★ | [How we built Ledgers for high throughput](https://www.moderntreasury.com/journal/behind-the-scenes-how-we-built-ledgers-for-high-throughput)（Modern Treasury） | 残高キャッシュ、行ロック、書き込みが集中する口座の非同期処理 |
| L4 ★ | [How to Scale a Ledger, Part II](https://www.moderntreasury.com/journal/how-to-scale-a-ledger-part-ii)（Modern Treasury） | posted / pending / available の 3 種類の残高 |
| L5 ★ | [How not to build a ledger](https://www.formance.com/blog/engineering/how-not-to-build-a-ledger)（Formance） | 残高のみ・単式・複式の比較 |
| L6 | [Books, an immutable double-entry accounting database service](https://developer.squareup.com/blog/books-an-immutable-double-entry-accounting-database-service/)（Square） | 3 テーブルの簡潔な複式台帳 |
| L7 | [Enforcing Immutability in your Double-Entry Ledger](https://www.moderntreasury.com/journal/enforcing-immutability-in-your-double-entry-ledger)（Modern Treasury） | 変更できる業務データと不変の台帳の分離 |
| L8 | [Two-Phase Transfers](https://docs.tigerbeetle.com/coding/two-phase-transfers/)（TigerBeetle） | 予約・確定・取消・期限切れ、部分確定 |
| L9 | [Implementing Stripe-like Idempotency Keys in Postgres](https://brandur.org/idempotency-keys)（Brandur Leach） | 冪等キーのテーブル設計、外部呼び出しを挟む場合の段階分け |
| L10 | [Designing robust and predictable APIs with idempotency](https://stripe.com/blog/idempotency)（Stripe） | 冪等キーの考え方と、クライアント側の再送方法 |
| L11 | [Ledger: Stripe's system for tracking and validating money movement](https://stripe.dev/blog/ledger-stripe-system-for-tracking-and-validating-money-movement)（Stripe） | 不変のイベントログと、残高が 0 に戻るべき勘定を使った異常検知 |

## ポイントシステム

| 番号 | 資料 | 参考になる点 |
|---|---|---|
| P1 | [Designing an Expiring-Points System on an RDBMS](https://dev.to/matsubo/designing-an-expiring-points-system-on-an-rdbms-with-benchmarks-5hk1)（Yuki Matsukura） | 付与・利用・引当の 3 テーブル、期限順の消費、ロック、PostgreSQL での計測 |
| P2 | [Designing and implementing a Point System with Cash-Out Support](https://dev.to/kanta1207/designing-and-implementing-a-point-system-with-cash-out-support-using-event-based-architecture-3mka)（kanta1207） | 残高を保存しない小規模な構成。**同時実行の制御には触れていない**ため、そのまま使わないこと |
| P3 | [みんサポのポイント機能を作る上で考えたこと](https://zenn.dev/mybest_dev/articles/9af01a440a27ed)（マイベスト） | 国内サービスの実例。獲得・消費・紐付けの 3 テーブルと、期限順の消費 |
| P4 | [Loyalty Points Backend](https://encore.dev/articles/ecommerce-loyalty-points-backend)（Encore） | 返品期間中の仮付与、最終利用日からの失効。自社製品の紹介を兼ねた記事 |
| P5 | [メルカードの常時ポイント還元開発の裏側](https://speakerdeck.com/mercari/behind-the-development-of-mercards-point-back-rewards-system)（メルペイ） | 付与額の計算とキャンペーン管理。台帳の話ではない |

## 法令・会計

| 番号 | 資料 | 参考になる点 |
|---|---|---|
| R1 | [前払式支払手段発行者の手続概要 (PDF)](https://lfb.mof.go.jp/kyusyu/content/list/015/maebarai.gaiyo_0804.pdf)（九州財務局） | 自家型・第三者型、基準日、1,000 万円、2 分の 1 以上の保全 |
| R2 | [前払式支払手段にかかる諸手続きのポイント (PDF)](https://lfb.mof.go.jp/tokai/content/kinyuukantoku4/maebaraishikipoint.pdf)（東海財務局） | FAQ に 6 か月の適用除外と、有償・無償の区分の考え方 |
| R3 | [基準日 FAQ (PDF)](https://www.s-kessai.jp/pdf/contact/kijunbiFAQ_202204.pdf)（日本資金決済業協会） | 無償ポイントの扱い。**確認時は 404 で原文を読めず、検索結果の抜粋のみ確認** |
| R4 | [「収益認識に関する会計基準」への対応について (PDF)](https://www.nta.go.jp/publication/pamph/hojin/kaisei_gaiyo2018/pdf/001.pdf)（国税庁） | スライド 20〜21 にポイント付与時の仕訳例と、法人税で前受けとする要件 |
| R5 | [法人税基本通達 2-1-39 の 3 の解説 (PDF)](https://www.nta.go.jp/law/joho-zeikaishaku/hojin/180530/pdf/%EF%BC%92%EF%BC%AE.pdf)（国税庁） | 利用時・失効時の収益計上。適用指針の設例 22 を加工した計算例 |
