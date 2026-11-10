# Database Design

## 1. 目的

この文書は、Ordering Context のアプリケーション設計を PostgreSQL 上の永続化設計に落とし込むための方針を定義する。

本プロジェクトでは、注文状態の正本、注文行、OutboxMessage、受信メッセージの処理済み記録、および運用者向け Inspection View を扱う。

対象となる主な設計関心は以下である。

- `Order` 集約の永続化
- 配送対象 DomainEvent を RabbitMQ に publish するための OutboxMessage の永続化
- 受信メッセージの重複処理を防ぐための ProcessedMessage の永続化
- 注文状態の正本と Inspection View の役割分離
- 非同期処理における失敗、矛盾、停滞の記録
- Application Service / Application Component のトランザクション境界との対応
- 顧客・運用者向けの注文状況参照、および未解決の Inspection View 一覧参照を支える検索設計

---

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

詳細な DDL は migration SQL または schema 定義で表現する。

---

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
| `outbox_messages` | RabbitMQ へ publish する予定のメッセージを保存する |
| `processed_messages` | 受信メッセージの処理済み記録を保存する |
| `order_inspection_views` | 運用者が確認すべき問題・停滞を保存する |

---

## 4. orders

`orders` は、`Order` 集約の現在状態を保存するテーブルである。

注文状態の正本は `orders` に保存される。

### 主なカラム

| カラム | 型の例 | 説明 |
| --- | --- | --- |
| `order_id` | varchar | 注文ID |
| `customer_id` | varchar | 顧客ID |
| `payment_method_id` | varchar | 注文時に選択された支払い方法を識別するID |
| `status` | varchar | 注文状態 |
| `cancellation_reason` | varchar nullable | 取消理由 |
| `created_at` | timestamp with time zone | 注文作成日時 |
| `status_changed_at` | timestamp with time zone | 現在の `status` に遷移した日時 |
| `confirmed_at` | timestamp with time zone nullable | 注文成立日時 |
| `cancelled_at` | timestamp with time zone nullable | 注文取消日時 |
| `version` | bigint | 楽観ロック用 version |

### primary key

初期実装では、`orders.order_id` を primary key とする。

これは、`OrderId` が Ordering Context における `Order` 集約の識別子であり、OutboxMessage、ProcessedMessage、Inspection View でも `order_id` を中心に関連付けるためである。

### customer_id / payment_method_id

`customer_id` は、注文を行った顧客を識別する。

`payment_method_id` は、注文受付時点で顧客が選択した支払い方法を識別する。

初期実装では、顧客および支払い方法そのものを Ordering Context のDBでは管理しない。

そのため、`customer_id` と `payment_method_id` に外部キーは設定しない。

`payment_method_id` は `Order` 集約の一部として保持し、商品確保成功後に Payment Simulator へ支払い確認を要求する際に利用する。

注文作成後に顧客や支払い方法を変更するユースケースは、初期実装では扱わない。

### status

`status` は以下のいずれかである。

```text
RECEIVED
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
CONFIRMED
CANCELLED
```

初期実装の `CreateOrderService` では、`Order.create(...)` の直後に `order.requestInventoryReservation(...)` を呼び出すため、注文作成処理の完了時点では通常 `AWAITING_INVENTORY_RESERVATION` になっている。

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

`created_at` だけでは、支払い確認待ちなど後続の状態へ遷移した時刻を正確に判断できない。

そのため、現在の状態に入った時刻として `status_changed_at` を保存する。

### version

`version` は、同一 `Order` に対する並行更新を検出するための楽観ロック用カラムである。

非同期メッセージ処理では、同じ `Order` に対する複数の結果メッセージが近いタイミングで処理される可能性がある。

複数のトランザクションが同じ `Order` を取得して更新しようとした場合、後勝ち更新により注文状態が壊れる可能性がある。

`version` により、古い状態を元にした更新を検出し、後勝ち更新を防ぐ。

初期実装では、JPA の `@Version` を利用する。

### cancellation_reason

`cancellation_reason` は、`status == CANCELLED` の場合に設定する。

```text
INVENTORY_SHORTAGE
PAYMENT_FAILED
```

`status != CANCELLED` の場合、`cancellation_reason` は `null` とする。

### 制約

- `order_id` は primary key
- `customer_id` は not null
- `payment_method_id` は not null
- `status` は not null
- `created_at` は not null
- `status_changed_at` は not null
- `version` は not null
- `status == CANCELLED` の場合、`cancellation_reason` を持つ
- `status != CANCELLED` の場合、`cancellation_reason` は持たない
- `status == CONFIRMED` の場合、`confirmed_at` を持つ
- `status != CONFIRMED` の場合、`confirmed_at` は持たない
- `status == CANCELLED` の場合、`cancelled_at` を持つ
- `status != CANCELLED` の場合、`cancelled_at` は持たない

状態遷移の正当性は、DB 制約ではなく `Order` 集約の振る舞いで保証する。

### index

`orders` では、StuckOrderDetector の滞留候補検索に加え、顧客向け注文一覧および運用者向け未完了注文一覧の参照を行う。

#### Stuck order の滞留候補検索

StuckOrderDetector は、検出対象の `status` と `status_changed_at < :cutoff` を条件として、滞留候補を検索する。

この検索を支援するため、以下の複合 index を使用する。

```sql
CREATE INDEX idx_orders_status_status_changed_at
    ON orders (status, status_changed_at);
```

先頭の `status` で検出対象の中間状態に絞り込み、`status_changed_at` で閾値以前の候補を検索する。

#### 顧客向け注文一覧参照

顧客向け注文一覧では、指定された `customer_id` に紐づくすべての注文を取得する。

注文状態による絞り込みは行わず、`created_at DESC, order_id DESC` の順に取得する。

この検索を支援するため、以下の複合 index を使用する。

```sql
CREATE INDEX idx_orders_customer_created_id
    ON orders (customer_id, created_at DESC, order_id DESC);
```

`customer_id` で対象顧客の注文に絞り込み、`created_at` と `order_id` を使用して取得順序およびカーソルによる取得位置を決定する。

#### 運用者向け未完了注文一覧参照

運用者向け注文一覧では、以下の状態にある注文を取得する。

```text
RECEIVED
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

取得順序は `created_at ASC, order_id ASC` とする。

対象となる注文状態は固定されているため、以下の partial index を使用する。

```sql
CREATE INDEX idx_orders_incomplete_created_id
    ON orders (created_at ASC, order_id ASC)
    WHERE status IN (
        'RECEIVED',
        'AWAITING_INVENTORY_RESERVATION',
        'AWAITING_PAYMENT_CONFIRMATION'
    );
```

対象状態にある注文だけを index に含め、`created_at` と `order_id` を使用して取得順序およびカーソルによる取得位置を決定する。

partial index の利用を想定するため、Query の SQL では対象となる注文状態を固定条件として指定する。

---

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

一意制約は以下とする。

```text
unique(order_id, product_id)
```

### 補足

`order_lines` は、注文作成後に追加・削除・変更しない。

注文行の変更を扱うユースケースは、初期実装では対象外とする。

---

## 6. outbox_messages

`outbox_messages` は、配送対象 DomainEvent を RabbitMQ に publish するために保存するメッセージ配送予定情報である。

Application Service は RabbitMQ に直接 publish しない。

Application Service は、`Order` の保存と OutboxMessage の保存を同一トランザクションで行う。

OutboxPublisher は commit 後に、一定時間 `PROCESSING` のままになっている OutboxMessage の再配送可能化、`PENDING` の処理開始、および OutboxMessage の配送処理を順に起動する。

RabbitMQ への publish と publish 結果に応じた状態更新は、`OutboxMessagePublishProcessor` が OutboxMessage 単位で行う。

### 主なカラム

| カラム | 型の例 | 説明 |
| --- | --- | --- |
| `id` | varchar | OutboxMessage ID |
| `event_type` | varchar | RabbitMQ に publish する event の種類 |
| `aggregate_type` | varchar | 発生元集約種別 |
| `aggregate_id` | varchar | 発生元集約ID |
| `payload` | jsonb | publish するメッセージ payload |
| `exchange` | varchar | RabbitMQ exchange 名 |
| `routing_key` | varchar | RabbitMQ routing key |
| `status` | varchar | publish 状態 |
| `occurred_at` | timestamp with time zone | DomainEvent が発生した時刻 |
| `processing_started_at` | timestamp with time zone nullable | `PROCESSING` に遷移した時刻 |
| `processing_token` | varchar nullable | `PROCESSING` の処理試行を識別する token |
| `created_at` | timestamp with time zone | OutboxMessage を作成した時刻 |
| `published_at` | timestamp with time zone nullable | RabbitMQ publish 成功時刻 |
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

`processing_token` は処理試行ごとに発行し、古い配送処理の結果によって新しい処理状態が上書きされることを防ぐために利用する。

RabbitMQ への publish に成功した場合、`PUBLISHED` に更新し、`processing_started_at` と `processing_token` を `null` に戻す。

publish に失敗した場合は、`publish_failure_count` と `last_error` を更新する。

再試行可能な場合は `PENDING` に戻し、`processing_started_at` と `processing_token` を `null` に戻す。

publish 失敗回数が上限に達した場合は `FAILED` に更新する。

この場合も、`processing_started_at` と `processing_token` は `null` に戻す。

`FAILED` になった OutboxMessage は、`order_inspection_views` に `OUTBOX_PUBLISH_FAILED` として記録する。

### processing_token

`processing_token` は、OutboxMessage の処理試行を識別する token である。

`OutboxMessagePublishProcessor` は、`PROCESSING` として処理を開始した時点の `processing_token` を保持し、publish 結果を保存するときに DB 上の `processing_token` と一致することを条件に更新する。

これは、以下の競合を防ぐためである。

```text
処理試行 A が PROCESSING として publish 中
処理試行 A が一定時間を超える
StaleOutboxMessageRecoveryProcessor が PENDING に戻す
処理試行 B が同じ OutboxMessage を PROCESSING にする
処理試行 A が遅れて publish 結果を保存しようとする
```

この場合、処理試行 A の token と DB 上の token は一致しない。

そのため、処理試行 A による古い状態更新は保存しない。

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

`OrderReceived` と `ItemsReserved` は `Order` 集約内部で発生する DomainEvent であるが、初期実装では外部 Simulator へ配送しないため、OutboxMessage には変換しない。

### aggregate_type

初期実装では以下とする。

```text
Order
```

### aggregate_id

`aggregate_id` には、発生元 `Order` の `order_id` を保存する。

### payload

`payload` には、RabbitMQ に publish するメッセージの内容を JSON として保存する。

初期実装では PostgreSQL の `jsonb` 型を利用する。

メッセージの内容を JSON 構造として保存しつつ、必要に応じて調査時に内部項目を確認できるようにする。

初期実装では、payload 内部を通常の業務処理の検索条件として利用しない。

### exchange / routing_key

Ordering Context の OutboxMessage は、Ordering Context が所有する以下の exchange へ publish する。

```text
ordering.events
```

`routing_key` は配送対象イベントに応じて設定する。

```text
InventoryReservationRequired
  -> inventory.reservation.required

PaymentConfirmationRequired
  -> payment.confirmation.required

OrderConfirmed
  -> order.confirmed

OrderCancelled
  -> order.cancelled
```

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
- `status != PROCESSING` の場合、`processing_started_at` は null
- `status != PROCESSING` の場合、`processing_token` は null
- `created_at` は not null
- `publish_failure_count` は 0 以上

### index

#### 未配送メッセージの取得

`OutboxMessageProcessingStartProcessor` は、`status = 'PENDING'` の OutboxMessage を `created_at ASC` の順に取得する。

この検索を支援するため、以下の複合 index を使用する。

```sql
CREATE INDEX idx_outbox_messages_status_created_at
    ON outbox_messages (status, created_at);
```

#### 長時間 PROCESSING のままになっているメッセージの取得

`StaleOutboxMessageRecoveryProcessor` は、`status = 'PROCESSING'` かつ `processing_started_at < :threshold` の OutboxMessage を `processing_started_at ASC` の順に取得する。

この検索を支援するため、以下の複合 index を使用する。

```sql
CREATE INDEX idx_outbox_messages_status_processing_started_at
    ON outbox_messages (status, processing_started_at);
```

これらの検索では、複数の Processor が同じ OutboxMessage を取得しないよう、`FOR UPDATE SKIP LOCKED` を使用する。

RabbitMQ への publish 中は、候補取得時に使用した行ロックを保持しない。

### 補足

`outbox_messages` は OutboxPublisher が管理するメッセージ配送状態の正本である。

運用者が確認すべき配送失敗は、`order_inspection_views` に `OUTBOX_PUBLISH_FAILED` として記録する。

---

## 7. processed_messages

`processed_messages` は、受信メッセージの処理済み記録を保存するテーブルである。

受信側の冪等性を確保し、同じメッセージによる業務処理を繰り返さないために使用する。

初期実装では、受信したメッセージ本体を永続化して処理状態を管理する Inbox は実装しない。

処理済み記録として `message_id`、`consumer_name` などの情報のみを保存する。

### 主なカラム

| カラム | 型の例 | 説明 |
| --- | --- | --- |
| `message_id` | varchar | 受信メッセージの一意識別子 |
| `consumer_name` | varchar | メッセージを処理する consumer 名 |
| `message_type` | varchar | メッセージの種類 |
| `aggregate_id` | varchar nullable | 対象集約ID |
| `processed_at` | timestamp with time zone | 処理完了時刻 |

`aggregate_id` は、受信メッセージから `orderId` を取得できる場合、その値を保存する。

`orderId` 自体を取得できない `INVALID_MESSAGE` では null を許容する。

存在しない `orderId` を含むメッセージも `INVALID_MESSAGE` として記録できる必要があるため、`aggregate_id` に `orders.order_id` への外部キーは設定しない。

### consumer_name

`consumer_name` は RabbitMQ が自動生成する値ではなく、アプリケーション側で固定値として定義する。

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

`processed_messages` は status を持たない。

レコードが存在すること自体が、その consumer による処理済みを意味する。

### 制約

- `(message_id, consumer_name)` は primary key
- `message_type` は not null
- `processed_at` は not null
- `aggregate_id` は nullable

### 補足

`processed_messages` は注文の業務状態ではない。

これはメッセージ処理の技術的な記録であり、`Order` 集約には含めない。

重複メッセージを受信した場合、Application Service は `processed_messages` を確認し、すでに処理済みであれば `Order` を変更せずに処理を終了する。

楽観ロック競合などによりトランザクションが rollback された場合、`ProcessedMessage` は保存されない。

処理が完了していないメッセージを処理済みとして記録しないためである。

---

## 8. order_inspection_views

`order_inspection_views` は、運用者が注文処理中に検出された問題や停滞を確認するための Inspection View である。

このテーブルは注文状態の正本ではない。

注文状態の正本は `orders` に保存される。

`order_inspection_views` には、Outbox publish failure、現在の注文状態と矛盾する外部結果、処理できないメッセージ、および stuck order を記録する。

### 主なカラム

| カラム | 型の例 | 説明 |
| --- | --- | --- |
| `id` | varchar | Inspection View の ID |
| `order_id` | varchar nullable | 対象注文ID |
| `order_status` | varchar nullable | 検出時点の注文状態 |
| `issue_type` | varchar | 問題の種別 |
| `issue_key` | varchar | 同じ未解決の問題を重複記録しないための識別子 |
| `issue_reason` | text | 問題の説明 |
| `event_type` | varchar nullable | 関連する event type |
| `outbox_message_id` | varchar nullable | 関連する OutboxMessage ID |
| `message_id` | varchar nullable | 関連する受信メッセージ ID |
| `consumer_name` | varchar nullable | 関連する consumer 名 |
| `publish_failure_count` | integer nullable | 関連する publish failure count |
| `last_error` | text nullable | 最後のエラー内容 |
| `detected_at` | timestamp with time zone | 検出日時 |
| `suggested_action` | text nullable | 運用者向けの確認・対応方針 |
| `resolved` | boolean | 問題が解消済みか |
| `resolved_at` | timestamp with time zone nullable | 解消済みとして更新した日時 |

`order_id` は、検出した問題に関連する注文IDを特定できる場合、その値を設定する。

`order_status` は、対象となる `Order` が存在し、現在状態を取得できる場合に設定する。

`orderId` 自体を取得できない `INVALID_MESSAGE` では、`order_id` と `order_status` に null を許容する。

また、存在しない `orderId` を含むメッセージを `INVALID_MESSAGE` として記録する場合があるため、`order_id` に `orders.order_id` への外部キーは設定しない。

### issue_type

`issue_type` は、運用者が確認すべき問題の種別を表す。

初期実装で扱う `issue_type` は以下である。

```text
OUTBOX_PUBLISH_FAILED
CONFLICTING_MESSAGE
INVALID_MESSAGE
STUCK_ORDER
```

### issue_type ごとの意味

| issue_type | 意味 |
| --- | --- |
| `OUTBOX_PUBLISH_FAILED` | OutboxMessage の RabbitMQ publish 失敗回数が上限に達し、配送処理を継続できなくなった |
| `CONFLICTING_MESSAGE` | メッセージ自体は業務処理に利用できるが、現在の `Order` 状態と結果が矛盾している |
| `INVALID_MESSAGE` | 形式、必須項目、参照先などに問題があり、業務処理に利用できないメッセージを受信した |
| `STUCK_ORDER` | 一定時間以上、中間状態に留まっている注文を検出した |

`STUCK_ORDER` は、特定のメッセージ障害そのものを表すものではない。

RabbitMQ 経由のメッセージ配送、Simulator、Listener など、非同期処理のどこかで後続処理が進んでいない可能性を示す運用上の検出結果である。

### issue_type ごとの更新契機

`OUTBOX_PUBLISH_FAILED` は、`OutboxMessagePublishProcessor` が OutboxMessage の publish 失敗回数上限到達を検出し、OutboxMessage を `FAILED` に更新したときに記録する。

```text
outbox_messages.status = FAILED
  -> order_inspection_views.issue_type = OUTBOX_PUBLISH_FAILED
```

`CONFLICTING_MESSAGE` は、外部結果メッセージ自体は処理可能であるが、現在の `Order` 状態では受け入れられない場合に記録する。

```text
Order が受け入れられない結果メッセージ
  -> order_inspection_views.issue_type = CONFLICTING_MESSAGE
```

`INVALID_MESSAGE` は、メッセージとして業務処理できない入力を受信した場合に記録する。

```text
payload 形式不正 / 未知の message type / 必須項目欠落 / 存在しない orderId
  -> order_inspection_views.issue_type = INVALID_MESSAGE
```

`STUCK_ORDER` は、StuckOrderDetector が一定時間以上中間状態に留まっている注文を検出した場合に記録する。

```text
AWAITING_* and status_changed_at < now - threshold
  -> order_inspection_views.issue_type = STUCK_ORDER
```

### issue_key

`issue_key` は、同じ未解決の問題を重複して記録しないための識別子である。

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
```

同じ `issue_type` と `issue_key` を持つ未解決の問題がすでに存在する場合、新しい `order_inspection_views` レコードを作成しない。

同じ未解決の問題がDB上に重複して保存されないことは、後述の partial unique index によって保証する。

### suggested_action

`suggested_action` は、運用者向けの確認・対応方針を表す。

例:

```text
OUTBOX_PUBLISH_FAILED
  -> RabbitMQ の状態と OutboxPublisher のログを確認する

CONFLICTING_MESSAGE
  -> 受信メッセージと現在の Order 状態を確認する

INVALID_MESSAGE
  -> payload、message type、必須項目、orderId を確認する

STUCK_ORDER
  -> OutboxMessage、RabbitMQ queue、result consumer の状態を確認する
```

初期実装では、`suggested_action` は固定文言で設定する。

### resolved

`resolved` は、その問題が解消済みとして扱われているかを表す。

初期値は `false` とする。

`STUCK_ORDER` では、後続の StuckOrderDetector 実行時に現在の `Order` 状態を確認する。

現在の `Order` 状態が検出時の `order_status` から変化している場合は、その `STUCK_ORDER` を解消済みとして扱い、以下のように更新する。

```text
resolved = true
resolved_at = StuckOrderDetector の実行時刻
```

`OUTBOX_PUBLISH_FAILED`、`CONFLICTING_MESSAGE`、`INVALID_MESSAGE` は、初期実装では自動的に `resolved = true` へ更新しない。

### 制約

- `id` は primary key
- `issue_type` は not null
- `issue_key` は not null
- `issue_reason` は not null
- `detected_at` は not null
- `resolved` は not null
- `resolved == true` の場合、`resolved_at` を持つ
- `resolved == false` の場合、`resolved_at` は null
- `publish_failure_count` は null または 0 以上
- `(issue_type, issue_key)` は、`resolved = false` のレコード間で一意

### index

#### STUCK_ORDER の解消候補検索

`StuckOrderResolutionProcessor` は、`issue_type = 'STUCK_ORDER'` かつ `resolved = false` の Inspection View を対象に、解消候補を検索する。

この検索を支援するため、以下の複合 index を使用する。

```sql
CREATE INDEX idx_order_inspection_views_issue_type_resolved
    ON order_inspection_views (issue_type, resolved);
```

#### 未解決 Inspection View の一覧参照

運用者向け Inspection 一覧では、`resolved = false` のレコードを `detected_at ASC, id ASC` の順に取得する。

注文IDによる絞り込みは行わず、`order_id` が null のレコードも取得対象とする。

この検索を支援するため、以下の partial index を使用する。

```sql
CREATE INDEX idx_inspection_unresolved_detected_id
    ON order_inspection_views (detected_at ASC, id ASC)
    WHERE resolved = false;
```

#### 注文に紐づく未解決 Inspection View の検索

運用者向け注文詳細では、対象注文に関連する未解決の Inspection View を取得する。

また、運用者向け注文一覧では、対象注文に未解決の Inspection View が存在するかどうかを SQL の `EXISTS` 条件によって判定する。

StuckOrderDetector も、現在の注文状態に対する未解決の `STUCK_ORDER` が存在するかどうかを確認する。

これらの検索を支援するため、以下の partial index を使用する。

```sql
CREATE INDEX idx_inspection_unresolved_order
    ON order_inspection_views (order_id)
    WHERE resolved = false;
```

#### 未解決問題の重複記録防止

同じ `issue_type` と `issue_key` を持つ未解決の問題が重複して保存されないよう、以下の partial unique index を使用する。

```sql
CREATE UNIQUE INDEX uq_order_inspection_views_unresolved_issue
    ON order_inspection_views (issue_type, issue_key)
    WHERE resolved = false;
```

### 補足

`order_inspection_views` は、`orders` の状態を同期するための projection ではない。

注文状態の正本は `orders` であり、`order_inspection_views` は運用上確認すべき問題・停滞を補助情報として記録する。

問題を検出した処理では、必要に応じて同一トランザクション内で `order_inspection_views` に保存する。

このテーブルを更新しても `Order` 集約の状態は変更されない。

---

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

OutboxMessage として保存するのは、外部 Simulator へ配送する必要がある DomainEvent のみである。

これにより、以下の不整合を避ける。

```text
Order は更新されたが、対応するメッセージ配送予定が保存されない
```

RabbitMQ への publish は、このトランザクション内では行わない。

### 9.3 受信側冪等性の整合性

受信メッセージを処理する場合、`processed_messages` により重複処理を防ぐ。

同一の `(message_id, consumer_name)` がすでに存在する場合、そのメッセージは重複配送として扱い、`Order` を再変更しない。

`processed_messages` は status を持たない。

処理済みかどうかは、`processed_messages` に `(message_id, consumer_name)` のレコードが存在するかどうかで判定する。

### 9.4 Order 並行更新の整合性

同一 `Order` に対する複数の結果メッセージが、近いタイミングで処理される可能性がある。

そのため、`orders.version` により楽観ロックを行い、古い状態を元にした後勝ち更新を防ぐ。

楽観ロック競合は、業務的な矛盾そのものではない。

これは同一 `Order` に対する一時的な並行更新競合である。

楽観ロック競合時の再試行制御、および最大試行回数超過時の扱いは Application 層で行う。

### 9.5 Inspection View の位置づけ

`order_inspection_views` は、注文処理上の問題や停滞を確認するための運用者向け Inspection View である。

注文状態の正本ではない。

このテーブルは `orders` の状態を同期するための projection ではなく、運用上確認すべき情報を記録するために利用する。

`order_inspection_views` を更新しても、`Order` 集約の状態は変更されない。

### 9.6 Stuck order の位置づけ

`STUCK_ORDER` は、`Order` 集約のドメイン状態ではない。

`orders` が注文状態の正本であり、`order_inspection_views` は運用者向けの補助情報である。

`Order` 集約の状態は、以下のような中間状態のままである。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

これらの状態が一定時間進まない場合に、運用上の検出結果として `STUCK_ORDER` を Inspection View に記録する。

`Order` の状態が更新された際に、対応する `STUCK_ORDER` を同一トランザクションで解消済みへ更新する処理は行わない。

そのため、`Order` の状態が進んだ後も未解消の `STUCK_ORDER` が一時的に残ることを許容する。

後続の StuckOrderDetector 実行時に現在の `orders.status` を確認し、検出時の `order_status` から変化している `STUCK_ORDER` を以下のように更新する。

```text
resolved = true
resolved_at = StuckOrderDetector の実行時刻
```

---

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

---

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

---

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

注文成立により `OrderConfirmed` が発生した場合は、OutboxMessage として保存する。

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

注文取消により `OrderCancelled` が発生した場合は、OutboxMessage として保存する。

状態に合わない結果を受信した場合:

```text
processed_messages 確認
Order 取得
Order が結果を受け入れられない
order_inspection_views に CONFLICTING_MESSAGE を保存
processed_messages 保存
commit
```

---

### 10.4 処理できないメッセージ

メッセージとして業務処理できない場合は、`INVALID_MESSAGE` として `order_inspection_views` に記録する。

例:

```text
必須項目の欠落
未知の message type
payload の形式不正
存在しない orderId
値オブジェクトを生成できない値
```

`message_id` と `consumer_name` を取得できる場合は、同じメッセージの再処理を避けるために `processed_messages` も保存する。

```text
処理できないメッセージを受信
  -> order_inspection_views に INVALID_MESSAGE を保存
  -> processed_messages 保存
  -> commit
```

`message_id` 自体を取得できない場合は、同じメッセージを識別できない。

また、Inspection View に記録するために必要な識別情報も不足する。

そのため、初期実装では `order_inspection_views` および `processed_messages` には保存しない。

---

### 10.5 Outbox publish

OutboxPublisher は、注文作成や外部結果反映とは別に動作する。

OutboxPublisher 自体は各処理を順に起動するだけで、トランザクション境界を持たない。

各 Processor がそれぞれ独立したトランザクションで処理する。

#### 一定時間 `PROCESSING` のままになっている OutboxMessage の再配送可能化

`StaleOutboxMessageRecoveryProcessor` は、一定時間 `PROCESSING` のままになっている OutboxMessage を取得する。

同一トランザクション内で以下を行う。

```text
一定時間 PROCESSING のままになっている OutboxMessage を取得
processing_started_at を null に戻す
processing_token を null に戻す
status を PENDING に戻す
保存
commit
```

#### OutboxMessage の処理開始

`OutboxMessageProcessingStartProcessor` は、`PENDING` の OutboxMessage を取得する。

同一トランザクション内で以下を行う。

```text
PENDING OutboxMessage を取得
processing_token を発行
status を PROCESSING に更新
processing_started_at を設定
保存
commit
```

#### RabbitMQ への publish

`OutboxMessagePublishProcessor` は `PROCESSING` の OutboxMessage を1件ずつ処理する。

RabbitMQ への publish 中は、OutboxMessage の候補取得時に使用した行ロックを保持しない。

publish 結果を保存するときは、処理開始時の `processing_token` とDB上の `processing_token` が一致する場合だけ更新する。

成功時:

```text
RabbitMQ publish
processing_token の一致を確認
status を PUBLISHED に更新
published_at を設定
processing_started_at を null に戻す
processing_token を null に戻す
commit
```

再試行可能な publish 失敗時:

```text
RabbitMQ publish 失敗
processing_token の一致を確認
publish_failure_count を更新
last_error を更新
status を PENDING に戻す
processing_started_at を null に戻す
processing_token を null に戻す
commit
```

publish 失敗回数上限に達した場合:

```text
OutboxMessage を FAILED に更新
processing_started_at を null に戻す
processing_token を null に戻す
OrderInspectionView を OUTBOX_PUBLISH_FAILED として保存
commit
```

`FAILED` への更新と `OUTBOX_PUBLISH_FAILED` の Inspection View 保存は同一トランザクションで行う。

#### 並行実行時の排他

複数の OutboxPublisher が並行して実行される場合でも、同じ OutboxMessage を同時に処理開始しないよう、PostgreSQL の `FOR UPDATE SKIP LOCKED` を利用する。

`PENDING` の候補検索例:

```sql
SELECT *
FROM outbox_messages
WHERE status = 'PENDING'
ORDER BY created_at ASC
LIMIT :limit
FOR UPDATE SKIP LOCKED;
```

一定時間 `PROCESSING` のままになっている候補の検索例:

```sql
SELECT *
FROM outbox_messages
WHERE status = 'PROCESSING'
  AND processing_started_at < :threshold
ORDER BY processing_started_at ASC
LIMIT :limit
FOR UPDATE SKIP LOCKED;
```

---

### 10.6 Stuck order の検出

StuckOrderDetector は、StuckOrderResolutionProcessor と StuckOrderDetectionProcessor を順に実行する。

StuckOrderDetector 自体はトランザクションを持たない。

既存の `STUCK_ORDER` の解消確認と、新たな stuck order の検出は、それぞれ別の Processor、別のトランザクションで行う。

#### 既存の `STUCK_ORDER` の解消確認

`StuckOrderResolutionProcessor` は、現在の `orders.status` が検出時の `order_status` と異なる未解決の `STUCK_ORDER` を取得する。

PostgreSQL では、対象となる `order_inspection_views` の行を `FOR UPDATE SKIP LOCKED` で取得する。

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

取得した `STUCK_ORDER` は同一トランザクション内で以下のように更新する。

```text
resolved = true
resolved_at = StuckOrderDetector の実行時刻
```

更新を保存した後に commit する。

複数の Detector が並行実行された場合、他のトランザクションがロックしている `order_inspection_views` の行は待機せずスキップする。

#### 新たな stuck order の検出

`StuckOrderDetectionProcessor` は、対象の中間状態に一定時間以上留まっている `Order` を取得する。

対象となる status は以下である。

```text
AWAITING_INVENTORY_RESERVATION
AWAITING_PAYMENT_CONFIRMATION
```

現在の status に対する未解決の `STUCK_ORDER` がすでに存在する注文は、重複記録を避けるため検索対象から除外する。

PostgreSQL では、対象となる `orders` の行を `FOR UPDATE SKIP LOCKED` で取得する。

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

取得した候補について `OrderInspectionView` を作成し、同一トランザクション内で `order_inspection_views` に保存する。

```text
stuck Order を取得
OrderInspectionView を STUCK_ORDER として作成
order_inspection_views に保存
commit
```

複数の Detector が並行実行された場合、他のトランザクションがロックしている `orders` の行は待機せずスキップする。

ロック中の行は取得件数に含めず、ロックされていない候補を最大 `limit` 件取得する。

新たな stuck order の検索順は `status_changed_at` の古い順とする。

既存の `STUCK_ORDER` の解消確認では `detected_at` の古い順とする。

同じ注文の同じ status に対する未解決の `STUCK_ORDER` がDB上で重複して保存されないことは、8章で定義した partial unique index によって保証する。

`StuckOrderDetector` は `Order` 集約の状態を変更しない。

ただし、新たな stuck order の検出処理では対象の `orders` 行をロックするため、その行に対する他の更新は検出処理のトランザクション終了まで待機する場合がある。

`STUCK_ORDER` は結果整合性で扱い、`Order` 更新処理側から同時に解消済みへ更新しない。