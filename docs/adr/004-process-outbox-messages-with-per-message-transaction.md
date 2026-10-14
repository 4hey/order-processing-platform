# 004. Process outbox messages with per message transaction

## Status

Accepted

## Context

Ordering context では、Domain Event を RabbitMQ に publish するために Outbox Pattern を採用する。

注文作成や注文状態更新では、Domain Model の状態変更と対応する `outbox_messages` の保存を同一 database transaction で行う。  
その後、別コンポーネントである `OutboxPublisher` が `PENDING` の outbox message を `PROCESSING` に更新し、RabbitMQ に publish する。

OutboxPublisher は publish の結果に応じて `outbox_messages` を更新する。

- publish 成功時は `PUBLISHED` にする
- publish 失敗時は `publish_failure_count` と `last_error` を更新する
- `publish_failure_count` が `maxPublishFailureCount` に到達した場合は `FAILED` にする

ただし、RabbitMQ publish と database update は atomic ではない。  
RabbitMQ への publish は database transaction によって rollback できない。

もし batch 全体を 1 transaction として処理すると、batch 内の後続 message で database save / flush / commit failure が発生した場合、すでに RabbitMQ に publish 済みの message の database status update までまとめて rollback される可能性がある。

その場合、RabbitMQ には送信済みだが、database 上では publish 結果が保存されていない message が batch 内に複数発生し、次回以降の stale recovery と polling により再 publish される可能性が高くなる。

## Decision

`OutboxPublisher` は `PENDING` message を batch 取得して `PROCESSING` に更新するが、batch 全体を 1 transaction では publish しない。

各 outbox message の publish と status 更新は、`OutboxMessagePublishProcessor` が message 単位で処理する。
`OutboxMessagePublishProcessor` は、処理開始時に発行された `processing_token` が DB 上の `processing_token` と一致する場合だけ publish 結果を保存する。

`OutboxMessagePublishProcessor.publishOne(...)` を transaction boundary とする。

    OutboxPublisher
      - stale PROCESSING message を PENDING に戻す
      - stale recovery では processing_started_at と processing_token を clear する
      - PENDING message を batch 取得して PROCESSING に更新する
      - 各 message を OutboxMessagePublishProcessor に渡す
      - 1件の処理に失敗しても、残りの message 処理は継続する
      - batch 内に失敗があれば、最後に集約した ApplicationException を投げる

    OutboxMessagePublishProcessor
      - 1件の outbox message を処理する
      - RabbitMQ に publish する
      - processing_token が一致する場合だけ publish 結果に応じて outbox message state を更新する
      - publish failure count が上限に達した場合は OUTBOX_PUBLISH_FAILED の Inspection View を記録する
      - 1 message ごとの transaction 境界を持つ

RabbitMQ publish と publish 結果の保存については、以下の transaction model とする。

    1 outbox message = 1 transaction

RabbitMQ publish 失敗は `OutboxMessagePublishProcessor` 内で処理する。

    RabbitMQ publish 失敗 
      -> publish_failure_count を increment する
      -> last_error を更新する
      -> publish_failure_count が maxPublishFailureCount に到達したら FAILED にする
      -> outbox message の更新状態を保存する
      -> FAILED になった場合は OUTBOX_PUBLISH_FAILED の Inspection View を記録する
      -> commit する

Database save / flush / commit failure は publish failure として扱わない。

    DB save / flush / commit failure
      -> 対象 message の transaction は rollback される
      -> message は PROCESSING のまま残り得る
      -> stale recovery 後の polling cycle で再取得され得る
      -> 例外は OutboxPublisher に伝播する

`OutboxPublisher` は個々の message processing の失敗を catch し、失敗した message id を保持した上で、残りの message 処理を継続する。

Batch 処理終了後、失敗した message が存在する場合は、失敗 message ids と最初の原因例外を含む `ApplicationException` を投げる。

## Consequences

この設計により、database rollback の影響範囲を 1 outbox message に限定できる。

例えば message A の publish と status update が commit 済みであれば、後続の message B で database failure が発生しても、message A の status update は rollback されない。

    message A
      publish success
      status update success
      commit success

    message B
      publish success
      DB update / commit failure
      rollback only message B

この設計は exactly-once delivery を提供しない。

RabbitMQ publish が成功した後に database update / commit が失敗した場合、その message は database 上で `PROCESSING` のまま残り、stale recovery 後の polling cycle で再 publish される可能性がある。

したがって、OutboxPublisher の配送保証は at-least-once とする。

Duplicate delivery は、後続実装で consumer 側の冪等性により扱う。
具体的には、`processed_messages` により message id と consumer name の組み合わせを記録し、同一 consumer による同一 message の重複処理を防ぐ。

また、この設計では failure category を分離する。

    RabbitMQ publish failure:
      publish_failure_count と last_error に記録する

    DB persistence failure:
      publish failure としては記録しない
      message processing failure として伝播する
      対象 message は PROCESSING のまま残り得る

Inspection View 連携は、publish failure count が上限に到達した場合の `OUTBOX_PUBLISH_FAILED` 記録を対象とする。
同じ unresolved issue がすでに存在する場合、Inspection View は重複保存しない。

Metrics、alerting は、初期 OutboxPublisher 実装の対象外とする。

## Alternatives considered

### One batch = one transaction

最も単純な実装は、`OutboxPublisher.publishPendingMessages()` に `@Transactional` を付け、batch 全体を 1 transaction として処理する案である。

この案は採用しない。

理由は、batch 内で複数 message の RabbitMQ publish が成功した後、後続 message の database update / commit で失敗した場合、batch 全体の database update が rollback されるためである。

その結果、すでに RabbitMQ に publish 済みの複数 message が database 上では publish 結果未保存のまま残り、次回以降の stale recovery と polling で再 publish され得る。

配送保証は at-least-once のままだが、duplicate re-publish の影響範囲が batch 全体に広がる。

### Database save failure を catch して同じ transaction 内で処理を継続する

Batch transaction 内で database persistence exception を catch し、後続 message の処理を継続する案も考えられる。

この案は採用しない。

理由は、database exception 発生後、その transaction が rollback-only になっている可能性があるためである。  
例外を catch しても、最終 commit 時に batch 全体が rollback される可能性が残る。

また、persistence failure を握りつぶすと、障害が外部から観測しにくくなる。

### Database save failure を publish failure として扱う

Database save / flush / commit failure を `publish_failure_count` や `last_error` に記録する案も考えられる。

この案は採用しない。

理由は、RabbitMQ publish failure と database persistence failure は異なる failure category だからである。

`publish_failure_count` と `last_error` は、RabbitMQ publish failure を表す。  
Database に outbox state を保存できなかった failure を publish failure として扱うと、状態の意味が曖昧になる。

### Database と message broker をまたぐ分散 transaction を導入する

Database update と RabbitMQ publish を、2-phase commit などの分散 transaction により atomic に扱う案も考えられる。

この案は採用しない。

理由は、実装と運用が重く、broker・database・application の結合も強くなるためである。  
また、今回の portfolio scope に対して過剰であり、Outbox Pattern の目的とも合わない。

本システムでは、publisher の配送保証を at-least-once とし、重複配送は後続実装で consumer 側の冪等性により扱う。
