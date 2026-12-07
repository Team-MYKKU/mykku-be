# 어드민 API 운영 메모

어드민 API(`/admin/api/v1/**`)는 RestDocs 문서(`/docs/index.html`)를 만들지 않는다. 이 문서는 어드민 API를 직접 부르는 운영자가 알아야 할 지금 동작만 적는다. 적힌 응답 동작은 모두 지금 코드 그대로이고 테스트로 고정되어 있다. 바꾸려면 어드민 템플릿(`mykku-be-config`)과 함께 규약 변경으로 진행한다.

에러 응답 형식과 코드 목록은 [ERROR_CODES.md](ERROR_CODES.md)를 본다.

## 칭호 부여 — `POST /admin/api/v1/roles/{roleId}/members/{memberId}`

경로의 `{memberId}`는 이름과 달리 **회원 DB PK(숫자, `member.id`)** 이고, String `memberId`(앱 응답과 어드민 회원 화면에 보이는 아이디)가 아니다.

- 숫자가 아닌 값(예: String memberId `memberA`)을 넣으면 400 C106이고 아무것도 부여하지 않는다.
- 숫자로만 된 String memberId를 넣으면 그 숫자를 PK로 가진 회원에게 부여된다. 그 아이디의 회원이 아닐 수 있으니, 부르기 전에 대상 회원의 PK를 DB에서 확인한다.
- 그 PK의 회원이 없으면 404 MB001, 칭호가 없으면 404 RL001이다(칭호를 먼저 검사한다).
- 성공하면 201이고 `data`는 부여된 보유 칭호(`id`·`role`·`isRepresentative`·`earnedAt`)다. 응답에 대상 회원 식별자는 없다.
- 이미 가진 칭호를 다시 부여해도 201이다.
- 대표 칭호가 없는 회원이면 부여한 칭호가 대표 칭호가 된다(`isRepresentative: true`).
- 부여할 때마다 서버 INFO 로그 `admin assign role roleId={칭호 ID}, memberPk={회원 PK}, acquired={true|false}`를 남긴다. `acquired=false`는 이미 가진 칭호라 새로 만들지 않았다는 뜻이다.
- 이 API를 부르는 어드민 화면은 없고, 부여를 되돌리는 API도 없다.

## 응답 관례 (현행)

어드민 API는 엔드포인트마다 생성 상태 코드, 데이터 없는 응답의 `data` 값, 수상자 지정 메서드가 다르다. 아래 표가 지금 동작이다. 성공 응답 본문은 모두 `{"message": ..., "data": ...}` 모양이다.

### 생성

칭호 생성·칭호 부여만 201이고 나머지는 200이다.

| 엔드포인트 | 상태 | `message` |
|------------|------|-----------|
| `POST /admin/api/v1/roles` | 201 | 칭호 생성 성공 |
| `POST /admin/api/v1/roles/{roleId}/members/{memberId}` | 201 | 칭호 부여 성공 |
| `POST /admin/api/v1/boards` | 200 | 게시판이 생성되었습니다 |
| `POST /admin/api/v1/dailymessages` | 200 | 데일리 메시지가 생성되었습니다 |
| `POST /admin/api/v1/contests` | 200 | 공모전이 성공적으로 생성되었습니다. |
| `POST /admin/api/v1/events` | 200 | 이벤트가 성공적으로 생성되었습니다. |
| `POST /admin/api/v1/fannotes` | 200 | 팬노트가 생성되었습니다 |

데일리 메시지 생성 응답의 `data`는 `id`·`title`·`content`·`date`·`createdAt` 순서이고, `createdAt`은 저장한 행의 생성 시각이다.

### 삭제

DELETE 메서드로 지우는 아래 9개 API는 모두 200이다. 칭호 삭제만 `data`가 빈 객체 `{}`이고 나머지는 `null`이다. 앱 API 문서(`/docs/index.html` 개요)는 반환할 데이터가 없는 API의 `data`를 `{}`로 정했지만, 어드민 DELETE는 칭호 삭제를 빼고 `null`이다.

| 엔드포인트 | `data` | `message` |
|------------|--------|-----------|
| `DELETE /admin/api/v1/roles/{roleId}` | `{}` | 칭호 삭제 성공 |
| `DELETE /admin/api/v1/boards/{boardId}` | `null` | 게시판이 삭제되었습니다 |
| `DELETE /admin/api/v1/dailymessages/{id}` | `null` | 데일리 메시지가 삭제되었습니다 |
| `DELETE /admin/api/v1/contests/{contestId}` | `null` | 콘테스트가 삭제되었습니다 |
| `DELETE /admin/api/v1/events/{eventId}` | `null` | 이벤트가 삭제되었습니다 |
| `DELETE /admin/api/v1/fannotes/{id}` | `null` | 팬노트가 삭제되었습니다 |
| `DELETE /admin/api/v1/feeds/{feedId}` | `null` | 게시글이 삭제되었습니다 |
| `DELETE /admin/api/v1/feed-comments/{commentId}` | `null` | 댓글이 삭제되었습니다 |
| `DELETE /admin/api/v1/daily-message-comments/{commentId}` | `null` | 하루 덕담 댓글이 삭제되었습니다 |

게시판 글 일괄 삭제(`POST /admin/api/v1/boards/{boardId}/feeds/bulk-delete`)는 DELETE 메서드가 아니고, 200에 지운 수·남은 수(`deletedCount`·`remainingCount`)를 `data`로 준다.

### 수상자·당첨자 지정

둘 다 보낸 목록으로 수상자·당첨자를 바꾸는 요청인데 메서드가 다르다. 반대 메서드로 부르면 405 C202다.

| 엔드포인트 | 상태 | `message` |
|------------|------|-----------|
| `POST /admin/api/v1/contests/{contestId}/winners` | 200 | 수상자가 성공적으로 선정되었습니다. |
| `PUT /admin/api/v1/events/{eventId}/winners` | 200 | 당첨자가 성공적으로 선정되었습니다. (`dryRun`이 `true`면 당첨자 입력을 확인했습니다.) |

### 용어

어드민 콘테스트 API의 `message`는 생성만 '공모전'이라 쓰고 수정·삭제는 '콘테스트'라 쓴다. 운영 코드 식별자는 모두 `contest`다. `message`는 응답 규약이라 그대로 둔다.
