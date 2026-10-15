# Database Design

## 1. 目的

この文書は、Ordering Context のアプリケーション設計を PostgreSQL 上の永続化設計に落とし込むための方針を定義する。

本プロジェクトでは、注文状態の正本、注文行、OutboxMessage、受信メッセージの処理済み記録、運用者向け Query Model / Inspection View を扱う。

対象となる主な設計関心は以下である。

- `Order` 集約の永続化
- 配送対象 DomainEvent を RabbitMQ に publish するための OutboxMessage 永続化
- 受信メッセージの重複処理を防ぐための ProcessedMessage 永続化
- Command Model と運用者向け Query Model / Inspection View の分離
- 非同期処理における失敗、矛盾、滞留の記録
- Application Service / Application Component のトランザクション境界との対応

## 2. 対象範囲

本書で扱うものは以下である。

- `orders`
- `order_lines`
- `outbox_messages`
- `processed_messages`
- `order_inspection_views`
- 主な一意制約
- 主な外部キー
- 主な index 候補
- トランザクション境界との対応

本書では以下を詳細には扱わない。

- 詳細な DDL
- index の最終設計
- Spring Data JPA の mapping 詳細
- migration SQL の具体内容
- 本番運用向けのパーティショニング
- 本番運用向けのアーカイブ設計

詳細な DDL は、後続の migration SQL または schema 定義で表現する。

## 3. テーブル一覧

初期実装では、以下のテーブルを用意する。

```text
orders
order_lines
outbox_messages
processed_messages
order_inspection_views
```

各テーブルの責務は以下である。

| テーブル | 責務 |
| --- | --- |
| `orders` | `Order` 集約の現在状態を保存する |
| `order_lines` | `Order` 集約に含まれる注文行を保存する |
| `outbox_messages` | RabbitMQ へ publish する予定の message を保存する |
| `processed_messages` | 受信 message の処理済み記録を保存する |
| `order_inspection_views` | 運用者向けの Query Model / Inspection View を保存する |

## 4. orders

`orders` は、`Order` 集約の現在状態を保存するテーブルである。

注文状態の正本は `orders` に保存される。

### 主なカラム

| カラム | 型の例 | 説明 |
| --- | --- | --- |
| `order_id` | varchar | 注文ID |
| `customer_id` | varchar | 顧客ID |
| `status` | varchar | 注文状態 |
| `cancellation_reason` | varchar nullable | 取消理由 |
| `created_at` | timestamp | 注文作成日時 |
| `status_changed_at` | timestamp | 現在の `status` に遷移した日時 |
| `confirmed_at` | timestamp nullable | 注文成立日時 |
| `cancelled_at` | timestamp nullable | 注文取消日時 |
| `version` | bigint | 楽観ロック用 version |

### primary key

初期実装では、`orders.order_id` を primary key とする。

これは、`OrderId` が Ordering Context における `Order` 集約の識別子であり、OutboxMessage、ProcessedMessage、Query Model / Inspection View でも `order_id` を中心に関連付けるためである。

### status

`status` は以下のいずれかである。

```text
RECEIVED
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
CONFIRMED
CANCELLED
```

ただし、初期実装の `CreateOrderService` では、`Order.create(...)` の直後に `order.requestInventoryReservation(...)` を呼び出すため、API 応答時点では通常 `AWAITING_INVENTORY_RESERVATION` になっている。

### status_changed_at

`status_changed_at` は、現在の `status` に遷移した日時を表す。

これは `STUCK_ORDER` を検出するために利用する。

例:

```text
status = AWAITING_INVENTORY_RESERVATION
and status_changed_at < now - threshold
```

```text
status = AWAITING_PAYMENT_CONFIRMATION
and status_changed_at < now - threshold
```

`created_at` だけでは、支払い確認待ちに遷移した時刻を正確に判断できない。
そのため、現在状態に入った時刻として `status_changed_at` を保存する。

### version

`version` は、同一 `Order` に対する並行更新を検出するための楽観ロック用カラムである。

非同期 message 処理では、同じ `Order` に対する result message が近いタイミングで複数届く可能性がある。

例:

```text
PaymentConfirmationSucceeded
PaymentConfirmationFailed
```

複数の transaction が同じ `Order` を取得して更新しようとした場合、後勝ち更新により注文状態が壊れる可能性がある。

`version` により、古い状態を元にした更新を検出し、後勝ち更新を防ぐ。

初期実装では、JPA の `@Version` を利用する。

### cancellation_reason

`cancellation_reason` は、`status == CANCELLED` の場合に設定される。

```text
INVENTORY_SHORTAGE
PAYMENT_FAILED
```

`status != CANCELLED` の場合、`cancellation_reason` は `null` とする。

### 制約

- `order_id` は primary key
- `customer_id` は not null
- `status` は not null
- `created_at` は not null
- `status_changed_at` は not null
- `version` は not null
- `status == CANCELLED` の場合、`cancellation_reason` を持つ
- `status != CANCELLED` の場合、`cancellation_reason` は持たない
- `status == CONFIRMED` の場合、`confirmed_at` を持つ
- `status == CANCELLED` の場合、`cancelled_at` を持つ

状態遷移の正当性は、DB 制約ではなく `Order` 集約の振る舞いで保証する。

### index

StuckOrderDetector は、検出対象の `status` と `status_changed_at < :cutoff` を条件として、滞留候補を検索する。
この検索を支援するため、初期実装では以下の複合 index を作成する。

```sql
CREATE INDEX idx_orders_status_status_changed_at
    ON orders (status, status_changed_at);
```

先頭の `status` で検出対象の中間状態に絞り込み、`status_changed_at` で閾値以前の候補を検索する。

## 5. order_lines

`order_lines` は、`Order` 集約に含まれる注文行を保存するテーブルである。

`OrderLine` は独立した集約ではなく、`Order` 集約の内部要素である。

### 主なカラム

| カラム | 型の例 | 説明 |
| --- | --- | --- |
| `order_id` | varchar | 注文ID |
| `line_no` | integer | 注文行番号 |
| `product_id` | varchar | 商品ID |
| `quantity` | integer | 注文数量 |

### 制約

- `(order_id, line_no)` は primary key
- `order_id` は `orders.order_id` を参照する
- `product_id` は not null
- `quantity` は 1 以上
- 1つの注文内で同じ `product_id` を重複して持たない

一意制約の候補は以下である。

```text
unique(order_id, product_id)
```

### 補足

`order_lines` は、注文作成後に追加・削除・変更しない。

注文行の変更を扱うユースケースは、初期実装では対象外とする。

## 6. outbox_messages

`outbox_messages` は、配送対象 DomainEvent を RabbitMQ に publish するための永続化モデルである。

Application Service は RabbitMQ に直接 publish しない。

Application Service は、Order の保存と OutboxMessage の保存を同一トランザクションで行う。

OutboxPublisher は、commit 後に stale な `PROCESSING` の復旧、`PENDING` の処理開始、OutboxMessage 単位の配送処理を起動する。
RabbitMQ への publish と publish 結果に応じた状態更新は、OutboxMessagePublishProcessor が message 単位で行う。

### 主なカラム

| カラム | 型の例 | 説明 |
| --- | --- | --- |
| `id` | varchar | OutboxMessage ID |
| `event_type` | varchar | RabbitMQ に publish する event の種類 |
| `aggregate_type` | varchar | 発生元集約種別 |
| `aggregate_id` | varchar | 発生元集約ID |
| `payload` | jsonb | publish する message payload |
| `exchange` | varchar | RabbitMQ exchange 名 |
| `routing_key` | varchar | RabbitMQ routing key |
| `status` | varchar | publish 状態 |
| `occurred_at` | timestamp | DomainEvent が発生した時刻 |
| `processing_started_at` | timestamp nullable | PROCESSING に遷移した時刻 |
| `processing_token` | varchar nullable | PROCESSING の処理試行を識別する token |
| `created_at` | timestamp | OutboxMessage を作成した時刻 |
| `published_at` | timestamp nullable | RabbitMQ publish 成功時刻 |
| `publish_failure_count` | integer | publish 失敗回数 |
| `last_error` | text nullable | 最後の publish 失敗理由 |

### status

`status` は以下のいずれかである。

```text
PENDING
PROCESSING
PUBLISHED
FAILED
```

初期状態は `PENDING` とする。

処理開始時に `PROCESSING` に更新し、`processing_started_at` と `processing_token` を設定する。
`processing_token` は処理試行ごとに発行され、publish 結果を保存する際に古い処理試行による上書きを防ぐために使う。

RabbitMQ への publish に成功した場合、`PUBLISHED` に更新し、`processing_started_at` と `processing_token` を `null` に戻す。

publish に失敗した場合、`publish_failure_count` と `last_error` を更新する。
再試行可能な場合は `PENDING` に戻し、`processing_started_at` と `processing_token` を `null` に戻す。

publish 失敗回数上限に達した場合、`FAILED` に更新する。
この場合も `processing_started_at` と `processing_token` は `null` に戻す。

`FAILED` になった OutboxMessage は、`order_inspection_views` に `OUTBOX_PUBLISH_FAILED` として記録する。

### processing_token

`processing_token` は、OutboxMessage の処理試行を識別する token である。

OutboxMessagePublishProcessor は、PROCESSING として取得した時点の `processing_token` を保持し、publish 結果を保存するときに DB 上の `processing_token` と一致することを条件に更新する。

これは、以下の競合を防ぐためである。

```text
処理試行 A が PROCESSING として publish 中
処理試行 A が timeout を超える
stale recovery が PENDING に戻す
処理試行 B が同じ message を PROCESSING にする
処理試行 A が遅れて publish 結果を保存しようとする
```

この場合、処理試行 A の token と DB 上の token は一致しないため、処理試行 A の保存結果は採用しない。

想定する更新条件は以下である。

```sql
UPDATE outbox_messages
SET status = :status,
    processing_started_at = :processing_started_at,
    processing_token = :processing_token,
    published_at = :published_at,
    publish_failure_count = :publish_failure_count,
    last_error = :last_error
WHERE id = :id
  AND status = 'PROCESSING'
  AND processing_token = :expected_processing_token;
```

### event_type

`event_type` には、RabbitMQ へ publish する event の種類を保存する。

初期実装で OutboxMessage として保存する event type は以下である。

```text
InventoryReservationRequired
PaymentConfirmationRequired
OrderConfirmed
OrderCancelled
```

`OrderReceived` と `ItemsReserved` は `Order` 集約内部の状態変化を表す DomainEvent ではあるが、初期実装では外部 module / simulator へ配送する必要がないため、OutboxMessage には変換しない。

### aggregate_type

初期実装では、基本的に以下とする。

```text
Order
```

### aggregate_id

`aggregate_id` には、発生元 `Order` の `order_id` を保存する。

### payload

`payload` には、RabbitMQ に publish する message の内容を JSON として保存する。

初期実装では、PostgreSQL の `jsonb` 型を利用する。

これは、message payload を JSON 構造として保存しつつ、必要に応じて調査時に JSON 内の項目を参照できるようにするためである。

初期実装では、payload 内部を業務処理の検索条件として多用しない。
主な検索条件は `event_type`, `aggregate_type`, `aggregate_id`, `status`, `created_at` とする。

例:

```json
{
  "messageId": "msg-001",
  "orderId": "order-001",
  "customerId": "customer-001",
  "orderLines": [
    {
      "productId": "product-001",
      "quantity": 2
    }
  ],
  "occurredAt": "2026-01-01T10:00:00Z"
}
```

### exchange / routing_key

初期実装では、Ordering Context が発生させる外部配送対象イベントを単一の topic exchange で扱う。

```text
ordering.events
```

queue への振り分けは、`routing_key` と binding により行う。

初期実装では、複数の exchange を使い分けない。

### 制約

- `id` は primary key
- `event_type` は not null
- `aggregate_type` は not null
- `aggregate_id` は not null
- `payload` は not null
- `exchange` は not null
- `routing_key` は not null
- `status` は not null
- `occurred_at` は not null
- `status == PROCESSING` の場合、`processing_started_at` を持つ
- `status == PROCESSING` の場合、`processing_token` を持つ
- `status != PROCESSING` の場合、`processing_started_at` は持たない
- `status != PROCESSING` の場合、`processing_token` は持たない
- `created_at` は not null
- `publish_failure_count` は 0 以上

### 主な index 候補

OutboxPublisher が未配送 message を古い順に取得するため、以下の検索を想定する。

```sql
SELECT *
FROM outbox_messages
WHERE status = 'PENDING'
ORDER BY created_at
LIMIT 100
FOR UPDATE SKIP LOCKED;
```

この検索に対する index 候補は以下である。

```text
index(status, created_at)
```

stale な処理中 message の復旧では、以下の検索を想定する。

```sql
SELECT *
FROM outbox_messages
WHERE status = 'PROCESSING'
  AND processing_started_at < :threshold
ORDER BY processing_started_at
LIMIT 100
FOR UPDATE SKIP LOCKED;
```

この検索に対する index 候補は以下である。

```text
index(status, processing_started_at)
```

`FOR UPDATE SKIP LOCKED` は Infrastructure 上の実現方法である。
RabbitMQ publish 中には、これらの取得時の row lock を保持しない。

PostgreSQL では、OutboxPublisher が `PENDING` だけを取得する用途に絞る場合、以下の partial index も候補になる。

```sql
CREATE INDEX idx_outbox_messages_pending_created_at
ON outbox_messages (created_at)
WHERE status = 'PENDING';
```

注文単位で OutboxMessage の配送状況を調査するため、以下の検索を想定する。

```sql
SELECT *
FROM outbox_messages
WHERE aggregate_type = 'Order'
  AND aggregate_id = :order_id
ORDER BY created_at;
```

この検索に対する index 候補は以下である。

```text
index(aggregate_type, aggregate_id)
```

### 補足

`outbox_messages` は OutboxPublisher が管理する配送処理状態の正本である。

運用者向けに表示する配送失敗や再試行上限到達は、`order_inspection_views` に記録する。

## 7. processed_messages

`processed_messages` は、受信 message の処理済み記録を保存するテーブルである。

これは Inbox pattern の考え方に基づき、受信 message の重複処理を防ぐための処理済み記録テーブルである。

初期実装では、受信 message 全体を永続キューとして保存しない。

受信 message がすでに処理済みかどうかを判定するために、`message_id` と `consumer_name` を保存する。

### 主なカラム

| カラム | 型の例 | 説明 |
| --- | --- | --- |
| `message_id` | varchar | 受信 message の一意識別子 |
| `consumer_name` | varchar | message を処理する consumer 名 |
| `message_type` | varchar | message の種類 |
| `aggregate_id` | varchar nullable | 対象集約ID。対象注文を特定できない invalid message では null |
| `processed_at` | timestamp | 処理完了時刻 |

### consumer_name

`consumer_name` は、RabbitMQ が自動生成する値ではなく、アプリケーション側で固定値として定義する。

例:

```text
ordering.inventory-reservation-result-handler
ordering.payment-confirmation-result-handler
```

同じ `message_id` を複数の consumer が処理する可能性があるため、`message_id` 単独ではなく `(message_id, consumer_name)` で一意にする。

### 処理済み判定

処理済み判定では、`message_id` と `consumer_name` の組み合わせを見る。

```sql
SELECT 1
FROM processed_messages
WHERE message_id = :message_id
  AND consumer_name = :consumer_name;
```

レコードが存在する場合、その consumer では処理済みである。

レコードが存在しない場合、その consumer では未処理である。

`processed_messages` は status を持つ処理キューではない。
レコードの存在自体が「処理済み」を意味する。

### 制約

- `(message_id, consumer_name)` は primary key または unique key
- `message_type` は not null
- `processed_at` は not null

### 主な index 候補

対象注文単位で受信処理履歴を調査するため、以下の index を検討する。

```text
index(aggregate_id)
```

### 補足

`processed_messages` は、注文の業務状態ではない。

これは message 処理の技術的記録であり、`Order` 集約には含めない。

重複 message を受信した場合、Application Service は `processed_messages` を確認し、すでに処理済みであれば `Order` を変更せずに処理を終了する。

本番運用では保存期間やアーカイブ設計が必要になるが、初期実装では扱わない。

## 8. order_inspection_views

`order_inspection_views` は、運用者が注文処理上の異常や滞留を確認するための Query Model / Inspection View である。

このテーブルは注文状態の正本ではない。

注文状態の正本は `orders` に保存される。

`order_inspection_views` は、Outbox publish failure、状態に合わない外部結果、invalid message、stuck order、後続処理失敗などを運用者向けに参照しやすい形で保持する。

### 主なカラム

| カラム | 型の例 | 説明 |
| --- | --- | --- |
| `id` | varchar | Inspection View の ID |
| `order_id` | varchar nullable | 対象注文ID。特定できない invalid message では null を許容する |
| `order_status` | varchar nullable | 検出時点の注文状態。特定できない場合は null を許容する |
| `issue_type` | varchar | 問題の種別 |
| `issue_key` | varchar | 同じ未解決 issue を重複記録しないための識別子 |
| `issue_reason` | text | 問題の説明 |
| `event_type` | varchar nullable | 関連する event type |
| `outbox_message_id` | varchar nullable | 関連する OutboxMessage ID |
| `message_id` | varchar nullable | 関連する受信 message ID |
| `consumer_name` | varchar nullable | 関連する consumer 名 |
| `publish_failure_count` | integer nullable | 関連する publish failure count |
| `last_error` | text nullable | 最後のエラー内容 |
| `detected_at` | timestamp | 検出日時 |
| `suggested_action` | text nullable | 運用者向けの推奨対応 |
| `resolved` | boolean | issue が解決済みか |
| `resolved_at` | timestamp nullable | issue の解決日時 |

### issue_type

`issue_type` は、運用者が確認すべき問題の種別を表す。

設計上の issue type は以下である。

```text
OUTBOX_PUBLISH_FAILED
CONFLICTING_MESSAGE
INVALID_MESSAGE
STUCK_ORDER
FOLLOW_UP_PROCESS_FAILED
```

初期実装で扱う issue type は以下である。

```text
OUTBOX_PUBLISH_FAILED
CONFLICTING_MESSAGE
INVALID_MESSAGE
STUCK_ORDER
```

`FOLLOW_UP_PROCESS_FAILED` は将来拡張対象とする。

### issue_type ごとの意味

| issue_type | 意味 | 初期実装での扱い |
| --- | --- | --- |
| `OUTBOX_PUBLISH_FAILED` | OutboxMessage の RabbitMQ publish 失敗回数が上限に達し、`FAILED` になった | 実装対象 |
| `CONFLICTING_MESSAGE` | message 形式は正しいが、現在の Order 状態と矛盾する外部結果を受信した | 実装対象 |
| `INVALID_MESSAGE` | 必須項目不足、payload 不正、存在しない orderId など、処理できない message を受信した | 実装対象 |
| `STUCK_ORDER` | 一定時間以上 `AWAITING_INVENTORY_RESERVATION` または `AWAITING_PAYMENT_CONFIRMATION` に留まり、次の result message が返ってきていない | 実装対象 |
| `FOLLOW_UP_PROCESS_FAILED` | 通知や在庫解放など、Order 成立・取消後の後続処理が失敗した | 将来拡張 |

### issue_type ごとの更新契機

`OUTBOX_PUBLISH_FAILED` は、OutboxMessagePublishProcessor が OutboxMessage の publish 失敗回数上限到達を検出し、OutboxMessage を `FAILED` にしたときに記録する。

```text
outbox_messages.status = FAILED
  -> order_inspection_views.issue_type = OUTBOX_PUBLISH_FAILED
```

`CONFLICTING_MESSAGE` は、外部結果 message の形式は正しいが、現在の Order 状態と矛盾している場合に記録する。

```text
Order が受け入れられない result message
  -> order_inspection_views.issue_type = CONFLICTING_MESSAGE
```

`INVALID_MESSAGE` は、message として処理できない入力を受信した場合に記録する。

```text
invalid payload / unknown message type / missing required field
  -> order_inspection_views.issue_type = INVALID_MESSAGE
```

`STUCK_ORDER` は、StuckOrderDetector が中間状態で滞留している注文を検出した場合に記録する。

```text
AWAITING_* and status_changed_at < now - threshold
  -> order_inspection_views.issue_type = STUCK_ORDER
```

`FOLLOW_UP_PROCESS_FAILED` は、後続処理側 module / BC が失敗を検知し、失敗イベントを publish した場合に記録する将来拡張対象である。

```text
NotificationFailed / ReservedItemsReleaseFailed
  -> order_inspection_views.issue_type = FOLLOW_UP_PROCESS_FAILED
```

### issue_key

`issue_key` は、同じ未解決 issue を重複して記録しないための識別子である。

例:

```text
OUTBOX_PUBLISH_FAILED
  -> outboxMessageId

CONFLICTING_MESSAGE
  -> messageId + consumerName

INVALID_MESSAGE
  -> messageId + consumerName

STUCK_ORDER
  -> orderId + status

FOLLOW_UP_PROCESS_FAILED
  -> failureEventId
```

初期実装では、同じ `issue_type` と `issue_key` を持つ未解決 issue がすでに存在する場合、新しい `order_inspection_views` レコードを作成しない。

PostgreSQL では、以下の partial unique index を候補とする。

```sql
CREATE UNIQUE INDEX uq_order_inspection_views_unresolved_issue
ON order_inspection_views (issue_type, issue_key)
WHERE resolved = false;
```

### suggested_action

`suggested_action` は、運用者向けの確認・対応方針を表す。

例:

```text
OUTBOX_PUBLISH_FAILED
  -> RabbitMQ の状態と OutboxPublisher のログを確認する

CONFLICTING_MESSAGE
  -> 受信 message と現在の Order 状態を確認する

INVALID_MESSAGE
  -> payload、message type、必須項目、orderId を確認する

STUCK_ORDER
  -> OutboxMessage、RabbitMQ queue、result consumer の状態を確認する

FOLLOW_UP_PROCESS_FAILED
  -> 後続処理側の失敗理由を確認する
```

初期実装では、`suggested_action` は固定文言で設定する。

### resolved

`resolved` は、その issue が解決済みであるかを表す。
解決契機は `issue_type` により異なる。

`STUCK_ORDER` では、後続の StuckOrderDetector 実行時に現在の Order status が検出時の status と異なることを確認し、`resolved = true`、`resolved_at = StuckOrderDetector の実行時刻` に更新する。

初期実装では、`OUTBOX_PUBLISH_FAILED`、`CONFLICTING_MESSAGE`、`INVALID_MESSAGE` は自動解決しない。
これらの issue の解決方法は運用 UI や後続の運用フローで扱う将来拡張対象とする。

初期値は `false` とする。

### 制約

- `id` は primary key
- `issue_type` は not null
- `issue_key` は not null
- `issue_reason` は not null
- `detected_at` は not null
- `resolved` は not null
- `resolved_at` は、`resolved == true` の場合に設定する
- `resolved == false` の場合、`resolved_at` は null とする
- `publish_failure_count` は null または 0 以上

`order_id` と `order_status` は原則として設定する。

ただし、payload 破損や必須項目欠落により対象注文を特定できない `INVALID_MESSAGE` では、`order_id` と `order_status` は null を許容する。

### 主な index 候補

未解決の問題を確認するため、以下の index を検討する。

```text
index(resolved, detected_at)
```

注文単位で問題を確認するため、以下の index を検討する。

```text
index(order_id, detected_at)
```

問題種別ごとに確認するため、以下の index を検討する。

```text
index(issue_type, resolved)
```

同じ未解決 issue の重複作成を防ぐため、以下の partial unique index を検討する。

```sql
CREATE UNIQUE INDEX uq_order_inspection_views_unresolved_issue
ON order_inspection_views (issue_type, issue_key)
WHERE resolved = false;
```

### 補足

`order_inspection_views` は Query Model であり、Command Model ではない。

このテーブルは、`orders` の状態を同期するための projection ではなく、運用上確認すべき issue を記録するための Inspection View である。

初期実装では、issue を検出した処理の transaction 内で `order_inspection_views` に保存する。

このテーブルを更新しても、`Order` 集約の状態は変更されない。

`Order` 集約の状態を変更する場合は、必ず Application Service を通じて `Order` 集約の振る舞いを呼び出す。

`FOLLOW_UP_PROCESS_FAILED` は、Ordering Context が直接判定するものではない。
後続処理を担当する module / BC が失敗を検知し、失敗イベントを publish することで Inspection View に反映される。

初期実装では、後続処理失敗イベントの publish / consume は実装しない。

## 9. 主な制約

### 9.1 Order 集約の整合性

`orders` と `order_lines` は、`Order` 集約を永続化するためのテーブルである。

`order_lines` は `orders` に従属する。

```text
orders 1 --- n order_lines
```

`OrderLine` は単独では取得・更新しない。

### 9.2 Outbox の整合性

注文作成、商品確保結果反映、支払い確認結果反映では、`Order` の保存と `outbox_messages` の保存を同一トランザクションで行う。

ただし、DomainEvent のすべてを OutboxMessage として保存するわけではない。

OutboxMessage として保存するのは、外部 module / simulator へ配送する必要がある DomainEvent のみである。

これにより、以下の不整合を避ける。

```text
Order は更新されたが、対応する message が保存されない
```

RabbitMQ への publish は同一トランザクション内では行わない。

### 9.3 Inbox の整合性

受信 message を処理する場合、`processed_messages` により重複処理を防ぐ。

同一の `(message_id, consumer_name)` がすでに存在する場合、その message は重複配送として扱い、`Order` を再変更しない。

`processed_messages` は status を持たない。
処理済みかどうかは、`processed_messages` に `(message_id, consumer_name)` のレコードが存在するかどうかで判定する。

### 9.4 Order 並行更新の整合性

同一 `Order` に対する複数の result message が、近いタイミングで処理される可能性がある。

そのため、`orders.version` により楽観ロックを行い、古い状態を元にした後勝ち更新を防ぐ。

楽観ロック競合は、業務的な矛盾そのものではない。
これは同一 `Order` に対する一時的な並行更新競合である。

楽観ロック競合時の retry 制御、および最大試行回数超過時の error handling は、Application Service の呼び出し側で扱う。

### 9.5 Query Model の位置づけ

`order_inspection_views` は、注文処理上の異常や滞留を確認するための参照モデルである。

注文状態の正本ではない。

このテーブルは、`orders` の状態を同期するための projection ではなく、運用上確認すべき issue を記録するための Inspection View である。

初期実装では、issue を検出した処理の transaction 内で `order_inspection_views` に保存する。

`order_inspection_views` を更新しても、`Order` 集約の状態は変更されない。

### 9.6 Stuck order の位置づけ

`STUCK_ORDER` は、`Order` 集約のドメイン状態ではない。
`orders` が注文状態の正本であり、`order_inspection_views` は運用者向けの Inspection View である。

`Order` 集約の状態は、あくまで以下のような中間状態である。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

これらの状態が一定時間進まない場合に、運用上の観測結果として `STUCK_ORDER` を Inspection View に記録する。
初期実装では、Order 更新時に STUCK_ORDER を即時解決することはしない。
そのため、一時的に古い未解決 STUCK_ORDER が残ることは許容する。
後続の StuckOrderDetector 実行で現在の `orders` を確認し、現在の Order status が検出時の status から進んでいる issue を `resolved = true`、`resolved_at = StuckOrderDetector の実行時刻` に更新する。

## 10. トランザクション境界との対応

### 10.1 注文作成

注文作成では、以下を同一トランザクションで行う。

```text
orders 保存
order_lines 保存
outbox_messages 保存
```

処理イメージ:

```text
Order.create(...)
order.requestInventoryReservation(...)
OrderRepository.save(order)
OutboxMessageRepository.saveAll(deliverableEvents)
commit
```

RabbitMQ への publish は、このトランザクション内では行わない。

`OrderReceived` は初期実装では OutboxMessage として保存しない。
外部配送対象は `InventoryReservationRequired` である。

### 10.2 商品確保結果反映

商品確保結果の反映では、以下を同一トランザクションで行う。

```text
processed_messages 確認
orders 更新
outbox_messages 保存
processed_messages 保存
```

成功時:

```text
InventoryReservationSucceeded
  -> processed_messages 確認
  -> Order 取得
  -> order.markItemsReserved(...)
  -> orders 更新
  -> outbox_messages 保存
  -> processed_messages 保存
  -> commit
```

`ItemsReserved` と `PaymentConfirmationRequired` が発生する場合、初期実装では `PaymentConfirmationRequired` のみ OutboxMessage として保存する。

失敗時:

```text
InventoryReservationFailed
  -> processed_messages 確認
  -> Order 取得
  -> order.cancelDueToInventoryShortage(...)
  -> orders 更新
  -> outbox_messages 保存
  -> processed_messages 保存
  -> commit
```

状態に合わない結果を受信した場合:

```text
processed_messages 確認
Order 取得
Order が結果を受け入れられない
order_inspection_views に CONFLICTING_MESSAGE を保存
processed_messages 保存
commit
```

### 10.3 支払い確認結果反映

支払い確認結果の反映では、以下を同一トランザクションで行う。

```text
processed_messages 確認
orders 更新
outbox_messages 保存
processed_messages 保存
```

成功時:

```text
PaymentConfirmationSucceeded
  -> processed_messages 確認
  -> Order 取得
  -> order.confirmPayment(...)
  -> orders 更新
  -> outbox_messages 保存
  -> processed_messages 保存
  -> commit
```

失敗時:

```text
PaymentConfirmationFailed
  -> processed_messages 確認
  -> Order 取得
  -> order.cancelDueToPaymentFailure(...)
  -> orders 更新
  -> outbox_messages 保存
  -> processed_messages 保存
  -> commit
```

状態に合わない結果を受信した場合:

```text
processed_messages 確認
Order 取得
Order が結果を受け入れられない
order_inspection_views に CONFLICTING_MESSAGE を保存
processed_messages 保存
commit
```

### 10.4 Invalid message

message として処理できない場合は、`INVALID_MESSAGE` として `order_inspection_views` に記録する。

`message_id` と `consumer_name` を取得できる場合は、同一 message の再処理を避けるために `processed_messages` も保存する。

```text
Invalid message 受信
  -> order_inspection_views に INVALID_MESSAGE を保存
  -> processed_messages 保存
  -> commit
```

`message_id` 自体を取得できないほど payload が壊れている場合は、`processed_messages` による重複判定はできない。

この場合、Inspection View に記録するために必要な識別情報も不足するため、初期実装では永続的な issue 記録の対象外とする。

同じ message が即時再配送ループに入ることを避けるため、RabbitMQ listener container では listener 例外時に requeue しない設定とする。

初期実装では、このケース専用の dead-letter exchange / dead-letter queue は設定しない。

そのため、識別情報を取得できない invalid message は、初期実装では破棄される。

### 10.5 Outbox publish

OutboxPublisher は、注文作成や外部結果反映とは別トランザクションで動作する。
OutboxPublisher 自体は orchestration のみを担当し、各 Processor が transaction boundary になる。

```text
StaleOutboxMessageRecoveryProcessor
  stale PROCESSING OutboxMessage 取得
  processing_started_at / processing_token を null に戻す
  PENDING に戻す

OutboxMessageProcessingStartProcessor
  PENDING OutboxMessage 取得
  processing_token を発行
  PROCESSING に更新

OutboxMessagePublishProcessor
  PROCESSING OutboxMessage を処理する
  RabbitMQ publish
  processing_token が一致する場合だけ OutboxMessage を更新
  成功時は PUBLISHED に更新
```

publish に失敗した場合、`publish_failure_count` と `last_error` を更新する。
再試行可能な場合は `PENDING` に戻し、`processing_started_at` と `processing_token` を `null` に戻す。

publish 失敗回数上限に達した場合、以下を行う。

```text
outbox_messages.status を FAILED に更新
outbox_messages.processing_started_at を null に更新
outbox_messages.processing_token を null に更新
order_inspection_views に OUTBOX_PUBLISH_FAILED を保存
commit
```

### 10.6 Stuck order の検出

StuckOrderDetector は orchestration のみを担当し、トランザクションは持たない。
STUCK_ORDER の解決と新規検出は、それぞれ別 processor の別トランザクションで実行する。
両 processor の候補検索には PostgreSQL の native query と `FOR UPDATE SKIP LOCKED` を使用する。
解決は `order_inspection_views` 行、検出は `orders` 行をロックし、それぞれ同じ transaction 内で保存・commit するまで保持する。
複数 Detector が並行実行された場合、他 transaction がロック中の候補は待機せずスキップする。
ロック中の行は `limit` 件に数えず、ロックされていない候補を最大 `limit` 件取得する。

解決候補は、現在の `orders.status` が検出時の `order_status` と異なる未解決 STUCK_ORDER を、`detected_at` の古い順に取得する。

```sql
SELECT i.*
FROM order_inspection_views i
WHERE i.issue_type = 'STUCK_ORDER'
  AND i.resolved = false
  AND EXISTS (
      SELECT 1
      FROM orders o
      WHERE o.order_id = i.order_id
        AND o.status <> i.order_status
  )
ORDER BY i.detected_at ASC
LIMIT :limit
FOR UPDATE SKIP LOCKED;
```

検出候補は、対象の中間状態に `cutoff` より前から留まり、同じ注文・現在 status の未解決 STUCK_ORDER が存在しない Order を、`status_changed_at` の古い順に取得する。
`statuses` には `AWAITING_INVENTORY_RESERVATION` と `AWAITING_PAYMENT_CONFIRMATION` を渡す。

```sql
SELECT o.*
FROM orders o
WHERE o.status IN (:statuses)
  AND o.status_changed_at < :cutoff
  AND NOT EXISTS (
      SELECT 1
      FROM order_inspection_views i
      WHERE i.order_id = o.order_id
        AND i.order_status = o.status
        AND i.issue_type = 'STUCK_ORDER'
        AND i.resolved = false
  )
ORDER BY o.status_changed_at ASC
LIMIT :limit
FOR UPDATE SKIP LOCKED;
```

この検索には、`orders (status, status_changed_at)` の複合 index を使用する。

Detector 全体を直列化する distributed lock、ShedLock、leader election や、Outbox のような永続的な claim status / processing token は導入しない。
FOR UPDATE SKIP LOCKED により通常の重複処理を防止し、未解決 issue の partial unique index は database-level invariant として維持する。

```text
StuckOrderDetector.detect()
  -> StuckOrderResolutionProcessor
     BEGIN
     解決可能な STUCK_ORDER を検索・order_inspection_views 行をロック
     resolved = true と resolved_at を保存
     COMMIT
  -> StuckOrderDetectionProcessor
     BEGIN
     同じ注文・現在 status の未解決 STUCK_ORDER が存在しない stuck Order を検索・orders 行をロック
     order_inspection_views に STUCK_ORDER を保存
     COMMIT
```

StuckOrderDetector は Order の状態を変更しない。
ただし検出処理が取得した `orders` 行はロックされるため、その行に対する Order 更新は検出トランザクション終了まで待機し得る。
STUCK_ORDER は結果整合性で扱い、Order 更新処理側に STUCK_ORDER 解決処理を追加しない。

## 11. 初期実装で扱わないこと

初期実装では、以下は扱わない。

- 注文行の更新
- 顧客都合キャンセル
- 一部商品のみ成立
- 分割配送
- 返金
- 実決済サービスとの連携
- 実通知サービスとの連携
- 本格的な在庫テーブル
- 商品カタログテーブル
- 顧客テーブル
- `FOLLOW_UP_PROCESS_FAILED` の失敗イベント publish / consume
- OutboxMessage のアーカイブ
- ProcessedMessage の保存期間管理
- 本番運用向けのパーティショニング
