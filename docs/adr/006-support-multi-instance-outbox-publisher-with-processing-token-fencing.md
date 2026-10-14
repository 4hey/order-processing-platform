# ADR 006: Support multi-instance OutboxPublisher with processing token fencing

## Status

Accepted

## Context

Ordering context では、Domain Event を RabbitMQ に publish するために Outbox Pattern を採用している。

`OutboxPublisher` は `PENDING` の OutboxMessage を取得し、RabbitMQ に publish した後、publish 結果に応じて OutboxMessage の状態を更新する。

既存設計では、各 OutboxMessage の publish と status 更新を message 単位の transaction として処理し、配送保証は at-least-once としている。

一方、OutboxPublisher を複数 application instance で実行する場合、複数 instance が同じ `PENDING` message を同時に取得し、重複して処理する可能性がある。

また、message を処理中であることを database 上で表現しない場合、ある instance が message を取得した後に停止したとき、その message が再取得可能かどうかを判断できない。

そのため、複数 instance から OutboxPublisher を実行可能にしつつ、停止した処理試行を後続 instance が復旧できる仕組みが必要になる。

単純に `PENDING` message を `FOR UPDATE SKIP LOCKED` で取得し、RabbitMQ publish が完了するまで row lock を保持する方法も考えられる。

しかし、RabbitMQ publish は外部 I/O であり、その間 database row lock を保持すると transaction が長時間化する。

そのため、message の取得と RabbitMQ publish は別 transaction とし、publish 前に message を `PROCESSING` へ遷移させる。

この場合、application instance が `PROCESSING` へ更新した後に停止すると、その message は `PROCESSING` のまま残る。

これを復旧するため、一定時間以上 `PROCESSING` の message を復旧対象と判断し、`PENDING` へ戻す必要がある。

ただし、滞留処理の復旧と実際の処理試行は完全には同期できない。

例えば、古い処理試行が RabbitMQ publish を継続している間に別 instance がその message を復旧対象と判断し、`PENDING` へ戻して新しい処理試行を開始する可能性がある。

```text
instance A
  PROCESSING
  RabbitMQ publish 中

instance B
  滞留処理と判断
  PROCESSING -> PENDING
  PENDING -> PROCESSING
  新しい処理試行を開始

instance A
  RabbitMQ publish 完了
  古い処理結果を database に保存しようとする
```

このとき、古い処理試行が新しい処理試行の状態を上書きしない仕組みが必要になる。

## Decision

OutboxPublisher の multi-instance 実行には、以下を組み合わせる。

- `FOR UPDATE SKIP LOCKED`
- `PROCESSING` status
- 滞留処理の復旧 
- processing token による古い処理結果の上書き防止

OutboxMessage の状態遷移は以下とする。

```text
PENDING
  -> PROCESSING
  -> PUBLISHED

PENDING
  -> PROCESSING
  -> PENDING

PENDING
  -> PROCESSING
  -> FAILED
```

`PENDING -> PROCESSING` では、`processing_started_at` と `processing_token` を設定する。

`processing_token` は処理試行ごとに新しく生成する。

同じ OutboxMessage が滞留から復旧した後に再度 `PROCESSING` になった場合、以前とは異なる processing token を持つ。

```text
処理試行 1
  processing_token = token-A

滞留処理の復旧
  PROCESSING -> PENDING

処理試行 2
  processing_token = token-B
```

### Processing start

`OutboxMessageProcessingStartProcessor` は transaction 内で `PENDING` message を取得する。

取得には PostgreSQL の `FOR UPDATE SKIP LOCKED` を使用する。

```text
BEGIN

SELECT PENDING messages
FOR UPDATE SKIP LOCKED
LIMIT N

PENDING
  -> PROCESSING
  processing_started_at = now
  processing_token = new token

SAVE

COMMIT
```

これにより、複数 instance が同時に polling しても、同じ `PENDING` row を processing start の対象として取得しない。

RabbitMQ publish は、この transaction の commit 後に行う。

そのため、RabbitMQ publish 中は候補の row の database lock を保持しない。

### Stale processing recovery

`StaleOutboxMessageRecoveryProcessor` は、一定時間以上 `PROCESSING` のままとなっている OutboxMessage を復旧対象と判断する。

```text
status = PROCESSING
AND processing_started_at < threshold
```

対象 message は `FOR UPDATE SKIP LOCKED` で取得し、同じ transaction 内で `PENDING` に戻す。

```text
BEGIN

SELECT stale PROCESSING messages
FOR UPDATE SKIP LOCKED
LIMIT N

PROCESSING
  -> PENDING
  processing_started_at = null
  processing_token = null

SAVE

COMMIT
```

次回 processing start では、新しい processing token を生成する。

### Processing result fencing

RabbitMQ publish 後の状態保存では、processing start 時の token を expected token として使用する。

OutboxMessage の状態変更後に `processing_token` は null になるため、publish attempt 開始時の token を保持しておく。

Database の更新は、現在の row が同じ処理試行を表している場合にのみ実行する。

```sql
UPDATE outbox_messages
SET ...
WHERE id = :id
  AND status = 'PROCESSING'
  AND processing_token = :expectedProcessingToken
```

更新件数が 1 の場合のみ、現在の処理試行の結果として保存されたと判断する。

更新件数が 0 の場合、database 上の現在の処理試行と一致しないため、その処理結果を破棄する。

古い処理試行が publish 失敗によって `FAILED` へ遷移しようとした場合も同様とする。

processing token が一致せず OutboxMessage の更新が行われなかった場合、`OUTBOX_PUBLISH_FAILED` Inspection View も記録しない。

processing token は RabbitMQ への重複 publish 自体を防ぐものではない。

滞留処理の復旧と古い処理試行が競合した場合、古い処理試行と新しい処理試行の両方が RabbitMQ に publish する可能性は残る。

そのため、配送保証は既存設計と同じく at-least-once とする。

重複配送は consumer 側の `processed_messages` による冪等性で扱う。

## Consequences

OutboxPublisher を複数 application instance で同時実行できる。

`FOR UPDATE SKIP LOCKED` により、通常の processing start では複数 instance が同じ `PENDING` message を取得することを防げる。

RabbitMQ publish 中は database row lock を保持しないため、外部 I/O の待ち時間によって長時間 row lock を保持する必要がない。

application instance が `PROCESSING` への更新後に停止した場合でも、`processing_started_at` を利用して後続 instance が滞留 message を復旧できる。

processing token により、滞留処理の復旧後も継続していた古い処理試行が、新しい処理試行の database 状態を上書きすることを防げる。

例えば以下の場合、

```text
処理試行 A
  PROCESSING(token-A)

滞留処理の復旧
  PROCESSING -> PENDING

処理試行 B
  PROCESSING(token-B)

処理試行 A
  publish success
  UPDATE ... WHERE processing_token = token-A
```

database 上の最新 token は `token-B` であるため、処理試行 A の update は 0 件となる。

その結果、処理試行 B の状態は維持される。

一方で、この設計は exactly-once delivery を提供しない。

古い処理試行の RabbitMQ publish 自体は取り消せないため、滞留処理の復旧が実際には処理中の instance に対して発生した場合、重複 publish が発生する可能性がある。

この重複配送は at-least-once delivery の範囲として許容する。

また、`processing_timeout` は滞留判定の基準であり、短すぎる値を設定すると正常に実行中の処理試行を滞留と誤判定する可能性がある。

その場合でも processing token によって database 状態の上書きは防止されるが、重複 publish の可能性は高くなる。

OutboxPublisher 自体は transaction boundary を持たず、以下の application component を orchestration する。

```text
OutboxPublisher
  -> StaleOutboxMessageRecoveryProcessor
  -> OutboxMessageProcessingStartProcessor
  -> OutboxMessagePublishProcessor
```

processing start、stale recovery、message 単位の publish result persistence は、それぞれ独立した transaction boundary を持つ。

## Alternatives considered

### RabbitMQ publish が完了するまで row lock を保持する

`PENDING` message を `FOR UPDATE SKIP LOCKED` で取得した transaction の中で、そのまま RabbitMQ publish と status 更新まで行う案。

この方法では、取得した message を他 instance が滞留復旧することを防ぎやすい。

しかし、RabbitMQ publish という外部 I/O の間、database transaction と row lock を保持することになる。

broker の応答遅延や障害によって transaction が長時間化し、database resource と lock を保持し続ける可能性がある。

そのため、この案は採用しない。

### Optimistic locking version を fencing に使用する

OutboxMessage に version を持たせ、古い処理試行による更新を optimistic locking conflict として検出する案。

この方法でも古い処理結果による上書きを検出できる。

しかし、今回必要なのは OutboxMessage 全体の一般的な並列更新の検出ではなく、現在の処理試行と publish 結果の対応関係を識別することである。

processing token は、同一 OutboxMessage に対する各処理試行を識別できる。

そのため、古い処理結果による上書きを防止する仕組みとして processing token を採用する。

### Database と RabbitMQ をまたぐ分散 transaction を使用する

Database の OutboxMessage state 更新と RabbitMQ publish を分散 transaction により atomic に扱う案。

この方法では database state と broker publish の不整合を抑えられる。

しかし、実装と運用が複雑になり、database、broker、application 間の結合も強くなる。

既存ADRで定めた at-least-once delivery と consumer idempotency の方針に対して過剰であるため、この案は採用しない。