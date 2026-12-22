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

## 게시판 순서 — `PUT /admin/api/v1/boards/order`

앱 게시판 목록(`GET /api/v1/boards`)과 어드민 게시판 목록 화면은 표시 순서(`board.display_order`) 오름차순이고, 표시 순서가 같으면 게시판 ID 오름차순이다. 새 게시판은 그때의 가장 큰 표시 순서 + 1(맨 뒤)을 받는다.

- 요청은 JSON `{"boardIds": [3, 1, 2]}`이다. 지금 있는 게시판 ID를 빠짐없이, 한 번씩, 보일 순서대로 보낸다. 한 트랜잭션에서 보낸 순서대로 1부터 다시 매긴다.
- 성공하면 200이고 `message`는 `게시판 순서가 저장되었습니다`, `data.boards`는 저장한 뒤 지금 있는 게시판을 다시 읽은 목록(`id`·`title`·`logo`, 표시 순서 오름차순, 같으면 ID 오름차순)이다.
- ID가 빠지거나, 같은 ID가 두 번 있거나, 없는 게시판 ID가 섞이면 400 C101 `게시판 순서에는 지금 있는 게시판 ID를 빠짐없이 한 번씩만 보내야 합니다`이고 아무것도 바꾸지 않는다. 화면을 연 뒤 게시판이 추가·삭제되면 이렇게 실패하니 새로고침한 뒤 다시 저장한다.
- `boardIds`가 없으면 400 C101 `boardIds는 필수입니다`, 원소에 `null`이 있으면 400 C101 `boardIds에 빈 값(null)이 있습니다`다.
- 저장하면 서버 INFO 로그 `admin reorder boards boardIds=[...]`를 남긴다.
- 순서는 `display_order`만 바꾸는 UPDATE로 저장하므로, 같은 때 들어온 게시판 이름·로고 수정과 서로 덮어쓰지 않는다.
- UPDATE는 게시판 ID 오름차순으로 한 행씩 한다(매기는 값은 보낸 순서를 따른다). 순서 저장 두 개가 겹치면 같은 순서로 행을 잠가 교착 없이 뒤의 저장이 기다리고, 나중에 잠금을 얻은 저장의 순서가 남는다.
- 화면을 연 뒤 지워진 게시판은 위의 400으로 막힌다. 검사를 지난 뒤 지워졌다면 그 게시판만 빼고 저장되고 응답 `data.boards`에도 없다.

## 공식 계정 글 작성·수정

어드민은 회원 계정이 아니라서, 어드민이 쓰는 글은 설정한 공식 계정 회원의 글로 저장된다. 공식 계정은 바뀌지 않는 회원 PK `admin.official-account.member-pk`(숫자, `member.id`)로 정하고, 회원 아이디 `admin.official-account.member-id`(앱 응답과 어드민 회원 화면에 보이는 아이디)는 그 PK의 회원이 맞는지 확인하는 데 쓴다.

- 요청마다 PK로 회원을 찾고, 그 회원의 지금 아이디가 설정한 아이디와 같은지 본다(설정 값의 앞뒤 공백만 지우고 대소문자까지 그대로 비교한다).
- 막는 경우는 넷이고, 모두 이미지를 올리기 전에 막는다.
  - PK나 아이디 중 하나라도 비어 있으면 400 AD101 `공식 계정 회원 PK와 아이디(admin.official-account.member-pk, member-id)를 모두 설정해야 합니다`
  - 그 PK의 회원이 없으면(탈퇴 등) 400 AD101 `설정한 공식 계정 회원 PK의 회원을 찾을 수 없습니다(탈퇴했을 수 있습니다)`
  - PK 회원의 지금 아이디가 설정과 다르면 400 AD101 `공식 계정 회원의 지금 아이디가 설정한 아이디와 다릅니다(아이디를 바꿨거나 다른 회원일 수 있습니다)`
  - 닉네임이 없어 프로필이 미완성이면 400 AD101 `공식 계정 회원의 프로필(닉네임)이 아직 완성되지 않았습니다`
- 공식 계정이 아이디를 바꾸면 설정의 `member-id`도 바꿔야 한다. 바꾸기 전까지는 위 '아이디 다름'으로 막힌다. 그 아이디를 다른 회원이 가져가도 PK가 달라 그 회원의 글로 저장되지 않는다.

### 작성 — `POST /admin/api/v1/boards/{boardId}/feeds`

- 앱 글 작성(`POST /api/v1/feeds`)과 같은 multipart다. `request` 파트(JSON)는 `title`(필수, 255자 이하)·`content`(필수, 1000자 이하)·`tags`(7개 이하, 앞뒤 공백을 지우고 중복을 합친다)이고, `images` 파트는 0~10장이다. 게시판은 경로의 `{boardId}`다.
- 성공하면 200이고 `message`는 `공식 계정 글이 작성되었습니다`, `data`는 앱 글 작성 응답과 같은 모양이다.
- 태그가 진행 중인 콘테스트의 태그와 맞아도 콘테스트 참여 기록을 만들지 않는다(공식 계정은 수상 후보가 되지 않는다). 태그는 그대로 저장하고, 활동 이벤트(글 작성)는 앱 작성과 같이 발행한다.
- 없는 게시판은 404 BO001, 이미지가 11장 이상이면 400 FD102, 검증 실패는 400 C101(`제목은 필수입니다` 등)이다.
- 서버 INFO 로그 `admin create official feed id={글 ID}, boardId={게시판 ID}, memberPk={공식 계정 회원 PK}`를 남긴다.

### 수정 — `PATCH /admin/api/v1/feeds/{feedId}`

- 앱 글 수정(`PATCH /api/v1/feeds/{feedId}`)과 같은 multipart다. `request` 파트(JSON)는 `title`·`content`·`tags`·`deleteImageIds`이고 모두 생략할 수 있으며, `images` 파트는 더할 새 이미지다.
  - 보내지 않은 항목은 그대로 둔다. `tags`를 보내면 그 목록으로 통째로 바꾼다.
  - `deleteImageIds`는 이 글의 이미지 ID이고, 지우고 남는 이미지와 새 이미지를 합쳐 10장 이하여야 한다(넘으면 400 FD102, 이 글의 이미지가 아닌 ID는 400 FD103).
  - `title`·`content`를 보낼 때 빈 값이면 400 C101 `제목과 내용은 보낼 때 비워 둘 수 없습니다`다.
- 작성자 PK가 설정한 공식 계정 회원 PK인 글만 고칠 수 있다(위 확인을 먼저 지나야 한다). 다른 회원의 글(탈퇴 회원 글 포함)은 이미지를 올리기 전에 403 FD201로 막는다. 없는 글은 404 FD001이다.
- 성공하면 200이고 `message`는 `공식 계정 글이 수정되었습니다`, `data`는 앱 글 수정 응답과 같은 모양이다.
- 서버 INFO 로그 `admin update official feed id={글 ID}, memberPk={공식 계정 회원 PK}`를 남긴다.
- 삭제는 다른 글과 같이 `DELETE /admin/api/v1/feeds/{feedId}`다.

## 고정 글 — `PUT·DELETE /admin/api/v1/boards/{boardId}/pinned-feed`

게시판마다 고정 글은 최대 1개다(`board.pinned_feed_id`). 그 게시판의 아무 글이나 고정할 수 있고, 앱은 `GET /api/v1/boards/{boardId}/feeds/pinned`(REST Docs)로 받는다. 고정 글도 앱 글 목록·인기 글·상세에는 원래 자리에 그대로 나온다.

- 지정은 `PUT`에 JSON `{"feedId": 123}`이다. 성공하면 200이고 `message`는 `고정 글이 지정되었습니다`, `data`는 `{"boardId": ..., "feedId": ...}`다. 이미 고정 글이 있으면 바꾼다.
- 다른 게시판의 글이면 400 `{"code":"C101","message":"이 게시판의 글만 고정할 수 있습니다","invalidFeedIds":[123]}`이고 앞 고정은 그대로다. 없는 글은 404 FD001, 없는 게시판은 404 BO001, `feedId`가 없으면 400 C101 `feedId는 필수입니다`다.
- 해제는 `DELETE`다. 200이고 `message`는 `고정 글이 해제되었습니다`, `data`는 `null`이다. 고정 글이 없어도 200이고, 없는 게시판은 404 BO001이다.
- 화면이 본 고정 글을 조건으로 걸 수 있다. 지금 고정 글은 화면과 앱이 보는 값이다(고정 ID가 다른 게시판의 글을 가리키면 고정 없음). 조건이 지금 고정 글과 다르면 409 `{"code":"C301","message":"화면을 연 뒤 이 게시판의 고정 글이 바뀌었습니다. 새로고침해 지금 고정 글을 확인하세요"}`이고 고정은 그대로다. 조건을 빼면 조건 없이 바꾼다.
  - 지정: JSON에 `"expectedPinnedFeedId": 45`를 넣으면 지금 고정 글이 45일 때만, `"expectedPinnedFeedId": null`을 넣으면 고정 글이 없을 때만 바꾼다. 필드가 있는지로 조건 여부를 가른다.
  - 해제: `DELETE …/pinned-feed?expectedFeedId=45`면 지금 고정 글이 45일 때만 푼다. 고정 글이 없을 때도 409다.
- 지정·해제는 게시판 행을 쓰기 잠금(`SELECT … FOR UPDATE`)으로 읽은 뒤 조건을 보고 바꾼다. 같은 게시판의 지정·해제가 겹치면 뒤의 요청이 기다렸다가 앞 요청이 바꾼 값으로 조건을 검사한다. 기다리는 동안 게시판이 지워지면 404 BO001이다.
- 검사 순서는 게시판(404 BO001) → 화면이 본 고정 글(409 C301) → 글(404 FD001) → 다른 게시판의 글(400 C101)이다.
- 고정 글을 지우면(앱 삭제·어드민 단건·일괄 삭제·게시판 글째 삭제) 고정도 함께 풀린다. 게시판을 지우며 글을 옮기면 원래 게시판의 고정은 풀리고, 받는 게시판의 고정은 그대로다.
- 서버 INFO 로그 `admin pin feed boardId={게시판 ID}, feedId={글 ID}, previousFeedId={앞 고정 글 ID 또는 null}`·`admin unpin feed boardId={게시판 ID}, previousFeedId={...}`를 커밋 뒤에 남긴다. `previousFeedId`는 잠금을 얻은 뒤 읽은, 실제로 바꾸기 직전의 값이다.
- 고정하려는 글이나 지금 고정 글이 같은 순간에 지워지면 드물게 409(C302 또는 C301)가 온다.
  - 지금 고정 글의 삭제(고정을 푸는 UPDATE)와 지정·해제(게시판 행 잠금)가 서로의 잠금을 기다리면 MySQL이 한쪽을 되돌린다. 재현해 보면 늘 지정·해제 쪽이 409 C301이 되고 글 삭제는 그대로 끝났다(MySQL 8.0.46, 6번).
  - 이때 C301의 `message`는 기본 문구(`다른 요청이 처리 중입니다. 잠시 후 다시 시도해주세요`)라 위의 조건 불일치와 구별된다.
  - 글은 지워지고 고정은 남지 않으니 새로고침해서 확인한다.

## 공지사항 — `/admin/api/v1/notices`

앱 공지사항을 쓰는 API다. 게시판 글·이벤트와 콘테스트의 당첨자 발표 공지와는 별개다. 어드민 화면은 `/admin/notice`(목록)·`/admin/notice/create`(작성)·`/admin/notice/{noticeId}/edit`(수정)이다. 앱은 선택 인증 API `GET /api/v1/notices`(목록)·`GET /api/v1/notices/{noticeId}`(상세)로 읽는다(API 문서 '공지사항 API'). 토큰이 없어도 읽을 수 있고, 테스터 회원의 토큰이면 테스터만 공지도 보인다.

- 상태는 `DRAFT`(비공개)·`PUBLISHED`(게시)·`TESTER_ONLY`(테스터만) 세 값이다. `publishedAt`은 처음 일반 게시한 시각(KST, 마이크로초까지)이다. 비공개·테스터만으로 내려도 지우지 않고 다시 게시해도 바꾸지 않으며, 한 번도 일반 게시하지 않은 공지는 `null`이다(테스터만으로 공유해도 채우지 않는다).
- `TESTER_ONLY` 공지는 테스터로 지정한 회원(아래 '테스터 지정·해제')의 토큰을 보낸 앱 요청에만 보인다. 게시 시각 조건은 `PUBLISHED`와 같다(`publishedAt`이 있으면 지금 이하일 때). 앱 응답의 `publishedAt`은 `publishedAt`이 없으면 작성 시각이다. 어드민 고정 공지 수(경고)는 일반 회원 기준이라 테스터만 공지를 세지 않는다.
- 앱에 보이는 공지는 `PUBLISHED`이고 `publishedAt`이 지금(KST) 이하인 공지다. 앱 목록은 고정 공지를 먼저, 그다음 `publishedAt` 최신순(같으면 id가 큰 순)으로 준다. 어드민 목록 화면은 그중 고정 공지 수를 보여 주고 3개를 넘으면 경고만 띄운다. 서버는 고정 수를 막지 않는다.
- `PUBLISHED`로 두는 순간 앱 공지 API에 보인다. 로그인하지 않아도 읽을 수 있으므로 준비하는 공지는 `DRAFT`, 앱에서 시험해 볼 공지는 `TESTER_ONLY`로 둔다.
- 응답 `data`는 `id`·`title`·`content`·`status`·`isPinned`·`publishedAt`·`createdAt`·`updatedAt` 순서다. 작성·수정·전환 모두 저장한 뒤 DB에서 다시 읽은 값(시각은 마이크로초까지)이다.

### 작성 — `POST /admin/api/v1/notices`

- JSON `{"title": "…", "content": "…", "isPinned": true, "status": "DRAFT"}`다. 200이고 `message`는 `공지사항이 생성되었습니다`다.
- `status`가 `PUBLISHED`면 `publishedAt`이 지금 시각이 되고 바로 앱에 보인다. `DRAFT`·`TESTER_ONLY`면 `publishedAt`은 `null`이다. `TESTER_ONLY`는 바로 테스터에게만 보인다.

### 수정 — `PUT /admin/api/v1/notices/{noticeId}`

- JSON `{"title": "…", "content": "…", "isPinned": false}`다. 200이고 `message`는 `공지사항이 수정되었습니다`다.
- 제목·본문·고정만 바꾸고 상태·`publishedAt`은 그대로 둔다. 본문에 `status`를 넣어도 무시한다(모르는 필드).

### 게시 상태 전환 — `PATCH /admin/api/v1/notices/{noticeId}/status`

- JSON `{"status": "PUBLISHED"}`(또는 `"DRAFT"`·`"TESTER_ONLY"`)다. 200이고 `message`는 `공지사항 게시 상태가 변경되었습니다`다.
- `DRAFT`·`TESTER_ONLY` → `PUBLISHED`: 게시한 적이 없으면 `publishedAt`이 지금 시각이 되고, 있으면 그 값 그대로다.
- `PUBLISHED` → `DRAFT`·`TESTER_ONLY`, `TESTER_ONLY` → `DRAFT`, `DRAFT` → `TESTER_ONLY`: `publishedAt`은 그대로 남는다. 일반 게시한 공지를 테스터만으로 바꾸면 일반 회원에게서 바로 사라진다.
- 지금과 같은 상태를 보내도 200이고 상태·`publishedAt`은 그대로다. `updatedAt`만 지금 시각으로 바뀐다.

### 삭제 — `DELETE /admin/api/v1/notices/{noticeId}`

- 하드 삭제라 되돌릴 수 없다. 잠시 숨기려면 비공개로 내린다. 200이고 `message`는 `공지사항이 삭제되었습니다`, `data`는 `null`이다.
- 커밋 뒤 서버 INFO 로그 `admin delete notice noticeId={공지 ID}`를 남긴다. 어드민 개인 식별자가 없어 누가 지웠는지는 남지 않는다.

### 검증과 실패

- 제목은 필수이고 100자 이하, 본문은 필수이고 10,000자 이하다. 글자 수는 UTF-16 단위로 센다(이모지 같은 보충 문자는 2자). U+0020 이하 문자로만 된 값은 빈 값이다. 서버는 받은 값을 다듬지 않고 그대로 저장한다.
- 제목·본문 키가 있는데 빈 값·공백만·길이 초과이거나 `isPinned`·`status`가 없거나 `null`이면 400 C101이고 `message`는 필드 메시지다.
  - `제목은 필수입니다`, `제목은 100자 이하여야 합니다`, `본문은 필수입니다`, `본문은 10000자 이하여야 합니다`, `고정 여부는 필수입니다`, `게시 상태는 필수입니다`
  - 둘 이상 틀리면 `", "`로 잇고 순서는 정해져 있지 않다.
  - `isPinned`를 `pinned`처럼 다른 이름으로 보내면 그 키는 무시되고 `isPinned`가 없으므로 `고정 여부는 필수입니다`다.
- `title`·`content` 키가 없거나 `null`, 요청 본문이 비었거나 JSON 형식이 틀림, 모르는 `status`·소문자(`draft`), Jackson이 바꿀 수 없는 타입(예: `isPinned`에 `"yes"`)은 검증 전에 막혀 400 C101 기본 문구 `입력값이 올바르지 않습니다`다.
- Jackson이 바꿀 수 있는 값은 막지 않는다. 예: `"title":1`은 문자열 `"1"`로 받아 저장된다(`wire/jackson/deserialize.txt`의 '숫자 1 → String').
- `status`에 숫자(또는 숫자 문자열 `"2"`)를 보내면 상수 순서(0 `DRAFT`, 1 `PUBLISHED`, 2 `TESTER_ONLY`)로 받는다(Jackson 전역 설정). 그래서 상수 순서를 바꾸지 않는다. 2는 2026-12-20 `TESTER_ONLY`를 더하기 전에는 400 C101이었다. 3 이상은 400 C101이다.
- 같은 숫자라도 이벤트·콘테스트 공개 상태(`visibility`)와 뜻이 다르다. 공지 2는 테스터만이고 공개 상태 2는 공개다.
- 없는 공지(0·음수 id 포함, 처리 중 다른 요청이 지운 공지)는 404 NT001 `공지사항을 찾을 수 없습니다`다. 본문이 틀렸으면 없는 id여도 400 C101이 먼저다.
- 숫자가 아닌 id는 400 C106, JSON이 아닌 Content-Type(text/plain·폼·multipart)은 415 C203(M1~M3)이다. 어드민 세션이 없으면 본문 형식을 보기 전에 401 AD202다.

### 동시성

- 수정·게시·비공개·삭제는 각각 자기 컬럼만 바꾸는 조건부 UPDATE·DELETE 한 문장이다. 수정과 게시 전환이 겹쳐도 서로 덮어쓰지 않는다.
- 같은 항목을 두 요청이 바꾸면 나중에 커밋한 쪽이 남는다. 두 게시 요청이 겹쳐도 `publishedAt`은 먼저 정해진 값을 지킨다.
- 화면을 오래 열어 둔 관리자가 저장하면 그 사이 다른 관리자의 수정을 덮어쓴다. 수정 화면의 마지막 수정 시각을 확인하고 저장한다.

## 이벤트·콘테스트 공개 상태 — `visibility`

이벤트·콘테스트마다 공개 상태가 있다. 값은 `PRIVATE`(비공개)·`TESTER_ONLY`(테스터만)·`PUBLIC`(공개)이고 2026-12-20 배포 전에 있던 이벤트·콘테스트는 모두 `PUBLIC`이다.

- 앱 노출: `PUBLIC`은 모두에게, `TESTER_ONLY`는 테스터로 지정한 회원(아래)에게만, `PRIVATE`은 아무에게도 보이지 않는다. 숨긴 이벤트·콘테스트는 앱의 목록·개수·내 참여·내 당첨/수상에서 빠지고, ID로 부르면 없는 것과 같은 404(EV001·CN001)다. 출석·응모·구글폼과 피드 작성의 콘테스트 자동 참여도 막힌다. 당첨자·수상작·발표 공지처럼 인증 없는 조회는 토큰을 읽지 않아 테스터에게도 숨긴다.
- 피드 태그의 `isContest`는 `PUBLIC` 콘테스트의 태그만 센다. 콘테스트를 숨긴 동안 그 태그로 쓴 피드는 나중에 공개해도 참여로 잡히지 않는다(참여는 피드 작성 순간에만 기록).
- 어드민 화면과 어드민 API는 공개 상태와 관계없이 모두 보인다. 당첨자·응모자·참여자 지정·추첨·발표도 공개 상태와 관계없다.
- 공개 상태 변경(JSON `PATCH`)은 숫자를 상수 순서(0 `PRIVATE`, 1 `TESTER_ONLY`, 2 `PUBLIC`)로 받는다. 공지 `status`의 숫자와 뜻이 다르다(위 '검증과 실패'). 생성 폼(multipart)은 상수 이름만 받고 숫자는 400 C101이다.

### 생성 폼 필드 — `POST /admin/api/v1/events`·`POST /admin/api/v1/contests`

- multipart 폼에 `visibility`를 상수 이름(`PRIVATE`·`TESTER_ONLY`·`PUBLIC`)으로 넣는다. 보내지 않거나 빈 값이면 `PUBLIC`이다(이 필드가 생기기 전 의미). 모르는 값·소문자·숫자는 400 C101이고 이미지를 올리지 않는다.
- 생성과 공개 상태가 한 트랜잭션에 저장되므로 공개 노출 구간이 없다. 새 화면은 '비공개'를 미리 골라 보낸다.
- 수정 `PUT`에는 이 필드가 없다. 수정은 공개 상태를 바꾸지 않는다.

### 공개 상태 변경 — `PATCH /admin/api/v1/events/{eventId}/visibility`·`PATCH /admin/api/v1/contests/{contestId}/visibility`

- JSON `{"visibility": "TESTER_ONLY"}`다. 200이고 `message`는 `이벤트 공개 상태가 변경되었습니다`(콘테스트는 `콘테스트 공개 상태가 변경되었습니다`), `data`는 `{"id": 12, "visibility": "TESTER_ONLY"}`다. 같은 값으로 바꿔도 200이다.
- `visibility`가 없거나 `null`이면 400 C101 `공개 상태는 필수입니다`, 모르는 값·소문자·숫자 3 이상·빈 본문은 400 C101 기본 문구다. 없는 id(0·음수 포함)는 404 EV001·CN001이다.
- 공개 상태와 수정 시각(`updated_at`)만 바꾸는 UPDATE 한 문장이다. 이벤트·콘테스트 수정, 당첨자 지정의 저장은 공개 상태 컬럼을 쓰지 않으므로 겹쳐도 서로 덮어쓰지 않는다. 바꾸면 커밋 뒤 INFO 로그 한 줄(`admin change event visibility eventId=… visibility=…`, 콘테스트도 같은 꼴)을 남긴다.
- 테스터만 → 공개: 테스터가 남긴 출석·응모·참여·당첨 기록과 발표 공지가 그대로 공개된다. 시험용 이벤트·콘테스트는 공개하지 말고 지운다. 공개할 것은 공개 직전에 만들거나 새로 만든다.
- 공개 → 숨김: 참여·당첨한 일반 회원에게서도 사라진다. 기록은 지우지 않으므로 다시 공개하면 돌아온다. 활동 수·칭호는 되돌리지 않는다.
- 숨김으로 만든 뒤 공개한 이벤트·콘테스트는 앱 목록에서 그 사이 만든 공개 콘텐츠보다 뒤에 놓인다(목록은 등록일시 정렬).

## 같은 대상을 바꾸는 요청이 겹칠 때

아래 요청은 처리 전에 대상의 잠금을 먼저 잡는다. 행 쓰기 잠금(`SELECT … FOR UPDATE`)이나 날짜 이름 잠금(MySQL `GET_LOCK`)이다. 같은 대상의 요청이 겹치면 뒤의 요청이 앞 요청의 커밋을 기다렸다가 그 결과를 보고 처리한다. 응답과 남는 데이터는 두 요청을 차례로 보낸 것과 같다. 기다림이 MySQL 잠금 대기 상한(`innodb_lock_wait_timeout`, 서버 기본 50초)을 넘으면 409 C301 `다른 요청이 처리 중입니다. 잠시 후 다시 시도해주세요`다.

- 콘테스트 수상자 지정 `POST /admin/api/v1/contests/{contestId}/winners`: 콘테스트 행을 잠근다. 둘 다 200이고 참여작마다 수상 행은 하나다. 최종 수상자는 나중에 잠금을 얻은 요청의 목록이다. 뒤 요청의 응답에서 앞 요청이 이미 수상자로 둔 참여작의 `winnerId`는 앞 요청의 것이다.
- 이벤트 당첨자 지정 `PUT /admin/api/v1/events/{eventId}/winners`(`dryRun`이 `false`일 때): 이벤트 행을 잠근다. 둘 다 200이고 최종 당첨자는 나중에 잠금을 얻은 요청의 목록이다. 그 요청의 `addedCount`·`keptCount`·`removedCount`는 앞 요청이 커밋한 당첨자를 기준으로 센다. `dryRun`이 `true`인 확인 요청은 잠그지 않아 기다리지 않는다.
- 콘테스트 수정 `PUT /admin/api/v1/contests/{contestId}`·이벤트 수정 `PUT /admin/api/v1/events/{eventId}`: 콘테스트·이벤트 행을 잠근다(수상자·당첨자 지정과 같은 잠금). 수정과 지정이 겹치면 뒤 요청은 앞 요청이 커밋한 상태로 검사·저장한다. 지정이 먼저면 수정은 기간(콘테스트는 태그도)을 바꿀 때 400 CN116·EV105이고 그렇지 않으면 200이며 `WINNER_SELECTED`가 남는다. 수정이 먼저면 지정이 수정한 제목·기간·썸네일을 되돌리지 않고, 수정이 종료일을 미래로 옮겼으면 지정은 400 CN110·EV103이다. 같은 폼을 겹쳐 두 번 보내면 둘 다 200이고 이미지는 뒤 요청의 유지 목록과 새 이미지다. 앞 수정이 뺀 이미지를 뒤 수정이 유지 목록에 두면 400 CN112·EV104다. 이미지 업로드는 잠그기 전에 하고, 실패한 수정의 새 업로드는 지금처럼 지운다.
- 신고 처리 `PATCH /admin/api/v1/reports/{reportId}`: 신고 행을 잠근다. 같은 신고의 처리가 겹치면 뒤 요청은 차례로 보낸 두 번째 요청처럼 409 RP302 `이미 처리된 신고입니다`이고 DB에는 먼저 처리한 값(`status`·`processedAt`)이 남는다.
- 공식 계정 피드 수정 `PATCH /admin/api/v1/feeds/{feedId}`: 앱 피드 수정과 같은 처리라 피드 행을 잠근다. 같은 피드의 앱 수정·삭제와 겹치면 뒤 요청은 앞 요청이 커밋한 상태로 검사·저장한다(앞이 삭제면 404 FD001, 합친 이미지가 10장을 넘으면 400 FD102). 이미지 업로드는 잠그기 전에 하고, 실패한 수정의 새 업로드는 지운다.
- 피드 삭제 `DELETE /admin/api/v1/feeds/{feedId}`·일괄 삭제 `POST /admin/api/v1/boards/{boardId}/feeds/bulk-delete`·게시판 삭제(`feedAction=DELETE`): 딸린 행을 지우기 전에 피드 행을 잠근다. 일괄·게시판 삭제는 글 id 오름차순으로 한 건씩 잠가, 같은 글을 다른 순서로 고른 일괄 삭제끼리도 교착하지 않는다. 같은 피드의 앱 수정·삭제와 겹치면 뒤 요청은 앞 요청이 커밋한 상태로 처리된다. 어드민 삭제가 먼저면 앱 요청은 404 FD001이다. 앱 삭제가 먼저면 단건 삭제는 404 FD001, id를 고른 일괄 삭제는 400 C101(`invalidFeedIds`에 그 글)이고, 조건 일괄 삭제·게시판 삭제는 그 글을 빼고 지운다. 삭제가 처리되는 동안 다른 회원의 좋아요·댓글 등록은 삭제가 끝난 뒤 409 C302이고 저장되지 않는다. 그 피드 댓글에 다는 답글은 DB 교착으로 둘 중 한 요청이 409 C301이다(삭제가 거절되면 아무것도 지우지 않는다).
- 하루덕담 생성 `POST /admin/api/v1/dailymessages`·수정 `PUT /admin/api/v1/dailymessages/{id}`: 보낸 날짜(`date`)의 이름 잠금을 잡고 커밋·롤백 뒤에 푼다. 겹친 요청의 뒤쪽은 차례로 보낸 두 번째 요청과 같은 결과다. 그 날짜에 다른 덕담이 있게 되면(같은 날짜 생성, 다른 덕담을 그 날짜로 옮기는 수정) 409 DM301 `해당 날짜의 일상 메시지가 이미 존재합니다`이고 그 날짜 행은 하나다. 같은 덕담의 수정 폼을 겹쳐 두 번 보내면 둘 다 200이고 나중 값이 남는다. 날짜가 다른 요청은 날짜 잠금으로는 서로 기다리지 않는다(같은 덕담을 고치는 두 수정은 그 행 잠금에서 기다린다). 수정은 옮겨 가는 날짜만 잠그고 원래 날짜는 잠그지 않는다.

## 테스터 지정·해제 — `PUT·DELETE /admin/api/v1/members/{memberId}/tester`

경로의 `{memberId}`는 칭호 부여와 같이 **회원 DB PK(숫자)** 다. 본문이 없다.

- 지정 `PUT`은 200 `{"message": "테스터로 지정했습니다", "data": {"memberId": "tester01", "nickname": "테스터", "isTester": true}}`, 해제 `DELETE`는 `message` `테스터 지정을 해제했습니다`, `isTester: false`다. 응답에 회원 PK는 없다. 이미 그 상태여도 200이다(멱등).
- 없는 회원은 404 MB001, 숫자가 아닌 경로는 400 C106이다. 프로필을 아직 정하지 않은 회원도 지정할 수 있다(`memberId`·`nickname`이 `null`).
- 테스터 여부는 요청마다 DB에서 읽으므로 그 회원의 다음 앱 요청부터 반영된다. 다시 로그인할 필요가 없다. 탈퇴하면 지정도 함께 사라지고 다시 가입한 회원은 테스터가 아니다.
- 커밋 뒤 서버 INFO 로그 `admin change tester memberPk={회원 PK} isTester={true|false}`를 남긴다.
- 테스터 목록은 회원 목록 화면(`/admin/member`) 위 '테스터' 패널에 회원 PK 오름차순 최대 100명까지 보인다. 행마다 테스터 배지가 있다.
- 운영 규칙: 전용 테스트 계정만 지정한다. 테스트 콘텐츠로 받은 칭호·활동 수는 해제해도 남고, 그 칭호가 대표 칭호가 되면 그 계정의 공개 피드·댓글에서 일반 회원에게 보인다. 커뮤니티 알림 받는 회원 허용 목록과는 별개다.

## 목록 화면의 page·size·정렬과 신고 상세 id

- 데일리 메시지 목록(`GET /admin/dailymessage`)은 `page`가 0보다 작으면 400 C103, `size`가 1보다 작으면 400 C104다. 둘 다 틀리면 C103이 먼저다.
  - `PageableValidator`를 쓰는 다른 어드민 목록(신고·회원·콘테스트·이벤트 등)과 같이 HTML 화면이 아니라 JSON 에러 본문이다(예: `{"code":"C103","message":"페이지 번호는 0 이상이어야 합니다"}`).
  - `size` 상한은 없다. 1000을 넘어도 200 화면이다(`PageableValidator`를 쓰는 다른 어드민 목록은 1000을 넘으면 C104다). C104 `message`의 "1000 이하"는 이 목록에는 맞지 않는다.
  - `page`×`size`가 2,147,483,647을 넘으면 지금은 500 C402다.
- 덕질노트 목록(`GET /admin/fannote`)의 `sort`에는 엔티티 속성 이름(`id`·`title`·`subtitle`·`content`·`productionDate`·`coverImageUrl`·`createdAt`·`updatedAt`)을 쓴다. 첫 글자만 대문자로 써도 된다.
  - JPA가 적용할 수 없는 키가 `sort`에 하나라도 있으면 `sort` 없이 부른 것과 같은 기본 정렬(`createdAt` 내림차순)로 200이다. 요청한 `page`·`size`는 그대로 쓴다.
  - JPA가 적용할 수 없는 키: 없는 속성, 속성의 하위 경로(`createdAt.year` 등), 이름 조각이 없는 키(`_`·`__`·`_.` 등), 글자·숫자·`.`·`_` 밖의 문자(공백·`\` 등)가 든 키, 경로 조각이나 낙타 표기 단어가 1000개를 넘는 키
  - `page`·`size`는 지금처럼 Spring Data가 맞춰 해석해 C103·C104를 내지 않는다(음수 `page`는 첫 페이지다).
  - `page`×`size`가 2,147,483,647을 넘으면 지금은 500 C402다.
- 신고 상세(`GET /admin/report/{reportId}`)는 0 이하 id도 없는 id와 같은 404 RP001 JSON이다.

## 생성·수정 요청의 필수 값과 TEXT 칸 길이

- 콘테스트·이벤트·덕질노트·게시판 생성·수정(multipart)에서 필수 값 파트를 빼거나 날짜를 빈 값으로 보내면 400 C101이고 `message`는 그 필드의 메시지다.
  - `제목은 필수입니다`, `시작일은 필수입니다`, `종료일은 필수입니다`, `제작일은 필수입니다`, `썸네일 이미지는 필수입니다`(콘테스트·이벤트 생성), `로고는 필수입니다`(게시판 생성)
  - 여러 개가 빠지면 메시지를 `, `로 잇는다. 순서는 정해지지 않는다.
  - 날짜 형식이 틀리면 `message`는 Spring 형변환 실패 문장(`Failed to convert value of type ...`)이다. 이때는 다른 필수 값이 빠져도 이 문장 하나다.
- 당첨 공지 저장(`PUT /admin/api/v1/contests/{contestId}/winner-announcement`, `PUT /admin/api/v1/events/{eventId}/winner-announcement`)의 `announcedAt`이나 데일리 메시지 생성·수정의 `date`를 빼거나 `null`로 보내면 400 C101 `발표일은 필수입니다`·`날짜는 필수입니다`다. 형식이 틀리면 400 C101 `입력값이 올바르지 않습니다`다.
  - 빈 배열(`[]`), 빈 문자열, U+0020 이하 글자만 있는 문자열(`" "`·`"\t"` 등)도 형식 오류다. 같은 키가 두 번 오고 앞 값이 이런 값이면 뒤 값이 날짜여도 형식 오류다.
  - `"yyyy-MM-dd"` 문자열 말고도 `[연,월,일]` 배열과 정수(1970-01-01부터 센 날 수)는 지금처럼 날짜로 받는다.
- TEXT 칸(콘테스트·이벤트 `description`, 덕질노트 `content`, 당첨 공지 `content`)은 끝의 공백 문자(스페이스·탭·줄바꿈·CR·VT·FF)를 뺀 UTF-8이 65,535바이트를 넘으면 400 C101이다.
  - `message`는 `설명은 UTF-8 65535바이트 이하여야 합니다`(콘테스트·이벤트), `내용은 UTF-8 65535바이트 이하여야 합니다`(덕질노트), `본문은 UTF-8 65535바이트 이하여야 합니다`(당첨 공지)다.
  - 넘는 부분이 끝 공백 문자뿐이면 200이고 DB가 65,535바이트로 잘라 저장한다. 요청 값이 바뀌지 않고 저장까지 가는 경우만 그렇다. 콘테스트·이벤트·덕질노트 생성은 공백 문자만으로 된 값도 그대로 저장까지 가서 이렇게 잘린다.
  - 공백만으로 된 값은 수정과 당첨 공지에서는 그대로 저장되지 않는다. 65,535바이트를 넘어도 길이 에러가 아니다. 무엇을 공백으로 보는지는 둘이 다르다.
    - 콘테스트·이벤트·덕질노트 수정은 Kotlin `isBlank` 기준 빈 값을 NULL로 저장한다(200). 위 여섯 글자 말고 U+3000(전각 공백) 같은 유니코드 공백만으로 된 값도 빈 값이다.
    - 당첨 공지 저장은 U+0020 이하 글자(위 여섯 글자, NUL 같은 제어 문자)만으로 된 본문을 `@NotBlank` 위반으로 보아 400 C101 `본문은 필수입니다`다. 저장된 공지는 그대로다. U+3000은 공백으로 보지 않아 길이 검사로 간다.
  - 이 검사는 저장 직전에 한다. 요청 값 검증·기간 오류·없는 대상 같은 다른 에러가 먼저다.
  - 생성·수정 요청 모두 이 요청이 새로 올린 이미지를 지우려고 시도하지만, 지워진다고 보장하지 않는다. 400 C101 응답은 이미지가 지워졌다는 확인이 아니다.
    - 생성은 롤백 뒤 보상 삭제 실행기에 맡긴다. 실행기 큐가 가득 차면 맡기지 못하고 WARN 로그만 남긴 채 이미지를 남긴다.
    - 생성·수정 모두 저장소 삭제가 실패하면 WARN 로그만 남기고 이미지는 남는다.
  - 수상자 지정의 수상 설명(`description`, 255자)은 이 검사 대상이 아니다. 지금처럼 255자(코드 포인트)를 넘으면 409 C302이고, 넘는 부분이 끝 공백뿐이면 잘라 저장한다.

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
| `POST /admin/api/v1/boards/{boardId}/feeds` | 200 | 공식 계정 글이 작성되었습니다 |
| `POST /admin/api/v1/notices` | 200 | 공지사항이 생성되었습니다 |

데일리 메시지 생성 응답의 `data`는 `id`·`title`·`content`·`date`·`createdAt` 순서이고, `createdAt`은 저장한 행의 생성 시각이다.

### 삭제

DELETE 메서드로 지우는 아래 11개 API는 모두 200이다. 칭호 삭제만 `data`가 빈 객체 `{}`이고 나머지는 `null`이다. 앱 API 문서(`/docs/index.html` 개요)는 반환할 데이터가 없는 API의 `data`를 `{}`로 정했지만, 어드민 DELETE는 칭호 삭제를 빼고 `null`이다.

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
| `DELETE /admin/api/v1/boards/{boardId}/pinned-feed` | `null` | 고정 글이 해제되었습니다 |
| `DELETE /admin/api/v1/notices/{noticeId}` | `null` | 공지사항이 삭제되었습니다 |

게시판 글 일괄 삭제(`POST /admin/api/v1/boards/{boardId}/feeds/bulk-delete`)는 DELETE 메서드가 아니고, 200에 지운 수·남은 수(`deletedCount`·`remainingCount`)를 `data`로 준다.

### 수상자·당첨자 지정

둘 다 보낸 목록으로 수상자·당첨자를 바꾸는 요청인데 메서드가 다르다. 반대 메서드로 부르면 405 C202다.

| 엔드포인트 | 상태 | `message` |
|------------|------|-----------|
| `POST /admin/api/v1/contests/{contestId}/winners` | 200 | 수상자가 성공적으로 선정되었습니다. |
| `PUT /admin/api/v1/events/{eventId}/winners` | 200 | 당첨자가 성공적으로 선정되었습니다. (`dryRun`이 `true`면 당첨자 입력을 확인했습니다.) |

이벤트 당첨자 지정의 `memberIds`는 원소마다 앞뒤 공백을 지우고 빈 값을 버린다. `null` 원소도 빈 값처럼 버린다. 남는 값이 없으면 400 EV401 `당첨자 목록은 비어있을 수 없습니다`다. 없는 이벤트(404 EV001)와 끝나지 않은 이벤트(400 EV103)는 이 검사보다 먼저다. `memberIds` 자체가 없거나 `null`이면 400 C101 `입력값이 올바르지 않습니다`다.

### 용어

어드민 콘테스트 API의 `message`는 생성만 '공모전'이라 쓰고 수정·삭제는 '콘테스트'라 쓴다. 운영 코드 식별자는 모두 `contest`다. `message`는 응답 규약이라 그대로 둔다.
