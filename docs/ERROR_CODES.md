# MyKKU 에러 코드 목록

## 에러 응답 형식

모든 에러는 다음과 같은 구조를 가집니다. 클라이언트 분기는 `message`가 아니라 `code`로 하세요.

```json
{
  "code": "AU201",
  "message": "인증이 필요합니다"
}
```

예외로, 관리자 이벤트 당첨자 저장 API(`PUT /admin/api/v1/events/{eventId}/winners`)의 EV106 응답에는 저장할 수 없는 입력값 목록 `invalidMemberIds`(문자열 배열, 입력 순서, 중복 없음)가 더 붙습니다.

관리자 게시판 글 일괄 삭제 API(`POST /admin/api/v1/boards/{boardId}/feeds/bulk-delete`)가 `feedIds`에 그 게시판 글이 아닌 ID(다른 게시판 글이나 없는 글)가 있어 아무것도 지우지 않고 거절할 때도 C101 응답에 그 ID 목록 `invalidFeedIds`(숫자 배열, 입력 순서, 중복 없음)가 더 붙고, `message`는 "이 게시판의 글이 아닌 ID가 있어 아무것도 지우지 않았습니다"입니다.

관리자 고정 글 지정 API(`PUT /admin/api/v1/boards/{boardId}/pinned-feed`)가 다른 게시판의 글을 거절할 때도 C101 응답에 `invalidFeedIds`(그 글 ID 1개)가 더 붙고, `message`는 "이 게시판의 글만 고정할 수 있습니다"입니다. 관리자 게시판 순서 저장 API(`PUT /admin/api/v1/boards/order`)가 빠지거나 겹치거나 없는 게시판 ID를 거절하는 C101의 `message`는 "게시판 순서에는 지금 있는 게시판 ID를 빠짐없이 한 번씩만 보내야 합니다"입니다.

관리자 콘테스트·이벤트 생성·수정의 `description`, 덕질노트 생성·수정의 `content`, 당첨 공지 저장의 `content`가 끝의 공백 문자(스페이스·탭·줄바꿈·CR·VT·FF)를 빼고 UTF-8 65,535바이트를 넘으면 C101이고, `message`는 "설명은 UTF-8 65535바이트 이하여야 합니다"("내용은 …", "본문은 …")처럼 그 칸의 길이 메시지입니다.

관리자 데일리 메시지·덕질노트 목록 화면(`GET /admin/dailymessage`, `GET /admin/fannote`)은 page × size가 2,147,483,647을 넘어도 C103이 아니라 지금은 500 C402입니다. 데일리 메시지 목록의 C104는 size가 1보다 작을 때만이고 상한은 없습니다.

관리자 고정 글 지정·해제 API(`PUT·DELETE /admin/api/v1/boards/{boardId}/pinned-feed`)가 화면이 본 고정 글(`expectedPinnedFeedId`·`expectedFeedId`)과 지금 고정 글이 달라 거절하는 409 C301의 `message`는 "화면을 연 뒤 이 게시판의 고정 글이 바뀌었습니다. 새로고침해 지금 고정 글을 확인하세요"입니다. 코드 목록의 C301 `message`는 그대로입니다.

관리자 공식 계정 글 작성·수정 API(`POST /admin/api/v1/boards/{boardId}/feeds`, `PATCH /admin/api/v1/feeds/{feedId}`)의 AD101은 공식 계정을 쓸 수 없는 이유마다 `message`가 다릅니다(설정 없음·회원 없음·아이디 다름·프로필 미완성, [ADMIN_API.md](ADMIN_API.md) 참고). 코드 목록(`/api/error-codes`)의 AD101 `message`는 그대로 "잘못된 요청입니다"입니다.

## 에러 코드 체계

| Prefix | 도메인 | 설명 |
|--------|--------|------|
| C | Common | 공통 에러 |
| AD | Admin | 관리자 에러 |
| AU | Auth | 인증 에러 |
| BL | Block | 차단 에러 |
| BO | Board | 게시판 에러 |
| CN | Contest | 콘테스트 에러 |
| DM | DailyMessage | 하루 덕담 에러 |
| EM | Email | 이메일 에러 |
| EV | Event | 이벤트 에러 |
| FN | FanNote | 덕질노트 에러 |
| FD | Feed | 피드 에러 |
| IM | Image | 이미지 에러 |
| LK | Like | 좋아요 에러 |
| MB | Member | 회원 에러 |
| NT | Notice | 공지사항 에러 |
| NF | Notification | 알림 에러 |
| PR | Preference | 취향 에러 |
| RL | Role | 칭호 에러 |
| RP | Report | 신고 에러 |

### 번호 체계

- 001-099: NOT_FOUND (리소스 없음)
- 100-199: BAD_REQUEST (잘못된 요청)
- 200-299: UNAUTHORIZED/FORBIDDEN (인증/권한 오류)
- 300-399: CONFLICT (충돌)
- 400-499: INTERNAL_SERVER_ERROR/SERVICE_UNAVAILABLE (서버 오류)
- 500-599: TOO_MANY_REQUESTS (요청 제한)

번호 대역과 HTTP 상태가 다른 코드도 있습니다. 공통(C) 코드는 이 체계를 따르지 않고(예: C201은 404, C202는 405), 도메인 코드 중에서는 EV302·EV404가 404, EV303·EV401~EV403이 400입니다. HTTP 상태는 각 표의 값을 기준으로 하세요.

### 새 코드를 만들 때

- 도메인 코드는 위 번호 대역과 HTTP 상태를 맞춥니다. 이미 있는 값과의 중복·충돌은 300번대(409)로 만듭니다.
- 위 EV 코드 6개는 대역과 상태가 다른 역사적 예외입니다. 상태와 코드는 그대로 두고 새 예외는 만들지 않습니다.
- '이미 존재' 계열은 지금 400(LK101~LK104, RL101, RL103)과 409(BL301, BL302, MB301, MB302, EM301, RP301)가 섞여 있습니다. 기존 코드의 상태는 그대로 둡니다.
- 쓰지 않게 된 코드도 번호를 다른 의미로 다시 쓰지 않습니다.

### 현재 반환되지 않는 코드

정의되어 있지만 현재 어떤 API도 반환하지 않는 코드는 표의 메시지 열에 '(현재 반환되지 않음)'으로 표시합니다. 이 코드들도 코드 목록(`/api/error-codes`)에는 그대로 있고, 번호는 다른 의미로 다시 쓰지 않습니다.

- 던지는 곳이 없는 코드: AD001, AD102, AD201, AD401, AU401, BL002, C102, CN107, CN301, EM501, EV303, FN002, IM105, NF002, NF003, NF101, NF102, NF401, PR101~PR104, RL101, RL103, RL104
- 던지는 곳은 있지만 그 앞에서 다른 응답이 먼저 나가는 코드
  - CN106: 수상 순위가 1~3이 아니면 요청 검증에서 400 C101이 먼저 나갑니다.
  - IM102: 10MB를 넘는 파일은 IM102 검사 전에 업로드 한도(개발 서버 기준 파일 하나 10MB)에서 413 C205로 먼저 거부됩니다. 요청 전체가 50MB를 넘으면 앞단 프록시가 먼저 413을 돌려주고, 이때는 본문에 `code`가 없습니다.

요청 값 검증(C101)이 도메인 검사보다 먼저 걸러 내는 경우도 있어서, 표시가 없는 코드라도 모든 API에서 나오지는 않습니다. 각 API가 실제로 반환하는 에러는 API 문서의 에러 응답 항목을 기준으로 하세요.

---

## Common (C)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| C101 | INVALID_INPUT | 400 | 입력값이 올바르지 않습니다 (입력값 검증 실패 시에는 필드별 검증 메시지를 ", "로 이어 붙인 값으로 바뀝니다) |
| C102 | INVALID_SORT_DIRECTION | 400 | 잘못된 정렬 방향입니다. 'asc' 또는 'desc'를 사용해주세요 (현재 반환되지 않음) |
| C103 | INVALID_PAGE_NUMBER | 400 | 페이지 번호는 0 이상이어야 합니다 (page × size가 2,147,483,647을 넘을 때도 이 코드·메시지입니다) |
| C104 | INVALID_PAGE_SIZE | 400 | 페이지 크기는 1 이상 1000 이하여야 합니다 |
| C105 | MISSING_REQUEST_PARAMETER | 400 | 필수 요청 값이 누락되었습니다 |
| C106 | INVALID_PARAMETER_TYPE | 400 | 요청 값의 형식이 올바르지 않습니다 |
| C107 | INVALID_MULTIPART_REQUEST | 400 | multipart 요청 형식이 올바르지 않습니다 |
| C201 | ENDPOINT_NOT_FOUND | 404 | 요청한 API를 찾을 수 없습니다 |
| C202 | METHOD_NOT_ALLOWED | 405 | 지원하지 않는 HTTP 메서드입니다 |
| C203 | UNSUPPORTED_MEDIA_TYPE | 415 | 지원하지 않는 Content-Type입니다 |
| C204 | NOT_ACCEPTABLE | 406 | 지원하지 않는 Accept 형식입니다 |
| C205 | PAYLOAD_TOO_LARGE | 413 | 업로드 가능한 파일 크기를 초과했습니다 |
| C301 | RESOURCE_LOCK_CONFLICT | 409 | 다른 요청이 처리 중입니다. 잠시 후 다시 시도해주세요 |
| C302 | DATA_INTEGRITY_VIOLATION | 409 | 이미 존재하는 값이거나 참조할 수 없는 값입니다 |
| C401 | REDIS_CONNECTION_FAILURE | 500 | Redis 연결에 실패했습니다. 잠시 후 다시 시도해주세요 |
| C402 | INTERNAL_SERVER_ERROR | 500 | 서버 오류가 발생했습니다. 관리자에게 문의해주세요 |

## Admin (AD)

AD101(공식 계정 글 작성·수정)과 AD202(관리자 인증 없음) 외의 AD 코드는 현재 반환되지 않습니다.

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| AD001 | RESOURCE_NOT_FOUND | 404 | 요청한 리소스를 찾을 수 없습니다 (현재 반환되지 않음) |
| AD101 | INVALID_REQUEST | 400 | 잘못된 요청입니다 |
| AD102 | MISSING_REQUIRED_FIELD | 400 | 필수 필드가 누락되었습니다 (현재 반환되지 않음) |
| AD201 | INVALID_TOKEN | 401 | 유효하지 않은 관리자 토큰입니다 (현재 반환되지 않음) |
| AD202 | UNAUTHORIZED | 401 | 관리자 인증이 필요합니다 |
| AD401 | INTERNAL_ERROR | 500 | 서버 내부 오류가 발생했습니다 (현재 반환되지 않음) |

## Auth (AU)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| AU101 | OAUTH_USER_INFO_FAILED | 400 | 사용자 정보를 가져오는데 실패했습니다 |
| AU102 | MOBILE_LOGIN_NOT_SUPPORTED | 400 | EMAIL 제공자는 모바일 로그인을 지원하지 않습니다 |
| AU201 | UNAUTHORIZED | 401 | 인증이 필요합니다 |
| AU202 | INVALID_TOKEN | 401 | 유효하지 않은 토큰입니다 |
| AU203 | OAUTH_INVALID_TOKEN | 401 | 유효하지 않은 토큰입니다 |
| AU204 | OAUTH_ACCESS_DENIED | 403 | OAuth 접근이 거부되었습니다 |
| AU401 | OAUTH_EXTERNAL_SERVICE_ERROR | 503 | 외부 서비스 오류가 발생했습니다 (현재 반환되지 않음) |
| AU402 | OAUTH_SERVER_ERROR | 503 | OAuth 서버에서 오류가 발생했습니다 |

## Block (BL)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| BL001 | MEMBER_BLOCK_NOT_FOUND | 404 | 차단 정보를 찾을 수 없습니다 |
| BL002 | MEMBER_TO_BLOCK_NOT_FOUND | 404 | 차단할 사용자를 찾을 수 없습니다 (현재 반환되지 않음) |
| BL003 | KEYWORD_BLOCK_NOT_FOUND | 404 | 키워드 차단 정보를 찾을 수 없습니다 |
| BL101 | CANNOT_BLOCK_SELF | 400 | 자기 자신을 차단할 수 없습니다 |
| BL102 | KEYWORD_TOO_LONG | 400 | 키워드는 50자 이하여야 합니다 |
| BL103 | KEYWORD_EMPTY | 400 | 키워드를 입력해주세요 |
| BL104 | KEYWORD_LIMIT_EXCEEDED | 400 | 키워드는 최대 100개까지 등록할 수 있습니다 |
| BL301 | MEMBER_ALREADY_BLOCKED | 409 | 이미 차단된 사용자입니다 |
| BL302 | KEYWORD_ALREADY_BLOCKED | 409 | 이미 차단된 키워드입니다 |

## Board (BO)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| BO001 | BOARD_NOT_FOUND | 404 | 게시판을 찾을 수 없습니다 |
| BO101 | MOVE_TARGET_SAME_BOARD | 400 | 글을 옮길 게시판은 삭제할 게시판과 달라야 합니다 |
| BO102 | MOVE_TARGET_BOARD_NOT_FOUND | 400 | 글을 옮길 게시판을 지정하지 않았거나 찾을 수 없습니다 |
| BO301 | BOARD_HAS_FEEDS | 409 | 게시글이 있는 게시판은 글 처리 방식을 정해야 삭제할 수 있습니다 |

## Contest (CN)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| CN001 | CONTEST_NOT_FOUND | 404 | 콘테스트를 찾을 수 없습니다 |
| CN002 | CONTEST_WINNER_NOT_FOUND | 404 | 콘테스트 수상자를 찾을 수 없습니다 |
| CN003 | PARTICIPATION_NOT_FOUND | 404 | 콘테스트 참여 정보를 찾을 수 없습니다 |
| CN004 | WINNER_ANNOUNCEMENT_NOT_FOUND | 404 | 콘테스트 수상자 발표 공지를 찾을 수 없습니다 |
| CN101 | CONTEST_IMAGE_LIMIT_EXCEEDED | 400 | 콘테스트 이미지는 10개 이하여야 합니다 |
| CN102 | CONTEST_TAG_LIMIT_EXCEEDED | 400 | 콘테스트 태그는 7개 이하여야 합니다 |
| CN104 | TAG_TITLE_TOO_LONG | 400 | 태그는 20자 이하여야 합니다 |
| CN105 | TAG_INVALID_FORMAT | 400 | 태그는 한글, 영문, 숫자만 사용할 수 있습니다 |
| CN106 | INVALID_WINNER_RANK | 400 | 수상 순위는 1, 2, 3 중 하나여야 합니다 (현재 반환되지 않음) |
| CN107 | INVALID_WINNER_COUNT | 400 | 수상자는 1~3명이어야 합니다 (현재 반환되지 않음) |
| CN108 | DUPLICATE_WINNER_RANK | 400 | 중복된 수상 순위가 있습니다 |
| CN109 | PARTICIPATION_NOT_BELONG_TO_CONTEST | 400 | 해당 참여작은 이 콘테스트에 속하지 않습니다 |
| CN110 | CONTEST_NOT_EXPIRED | 400 | 종료되지 않은 콘테스트입니다 |
| CN111 | WINNER_NOT_ANNOUNCED | 400 | 아직 수상자가 발표되지 않았습니다 |
| CN112 | INVALID_KEEP_IMAGE_URLS | 400 | 유지할 이미지 목록에 이 콘테스트의 이미지가 아니거나 중복된 주소가 있습니다 |
| CN113 | CONTEST_TAG_REQUIRED | 400 | 콘테스트 태그는 1개 이상이어야 합니다 |
| CN114 | DUPLICATE_WINNER_PARTICIPATION | 400 | 같은 참여작을 중복해서 선정할 수 없습니다 |
| CN115 | DUPLICATE_WINNER_MEMBER | 400 | 한 회원은 한 콘테스트에서 한 번만 수상할 수 있습니다 |
| CN116 | PERIOD_OR_TAGS_LOCKED_AFTER_WINNER_SELECTED | 400 | 수상자를 선정한 뒤에는 콘테스트 기간과 태그를 바꿀 수 없습니다 |
| CN117 | INVALID_CONTEST_PERIOD | 400 | 콘테스트 시작일은 종료일보다 늦을 수 없습니다 |
| CN201 | NOT_WINNER_OWNER | 403 | 수상 소감을 수정할 권한이 없습니다 |
| CN301 | ALREADY_PARTICIPATED_WITH_FEED | 409 | 이 피드로 이미 참여한 콘테스트입니다 (현재 반환되지 않음) |

## DailyMessage (DM)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| DM001 | DAILY_MESSAGE_NOT_FOUND | 404 | 일상 메시지를 찾을 수 없습니다 |
| DM002 | DAILY_MESSAGE_COMMENT_NOT_FOUND | 404 | 일상 메시지 댓글을 찾을 수 없습니다 |
| DM101 | DAILY_MESSAGE_CONTENT_TOO_LONG | 400 | 일상 메시지 내용은 42자 이하여야 합니다 |
| DM102 | DAILY_MESSAGE_COMMENT_CONTENT_TOO_LONG | 400 | 일상 메시지 댓글은 1000자 이하여야 합니다 |
| DM103 | REPLY_DEPTH_EXCEEDED | 400 | 답글에는 답글을 작성할 수 없습니다 |
| DM201 | COMMENT_FORBIDDEN_ACCESS | 403 | 댓글에 접근할 권한이 없습니다 |
| DM301 | DAILY_MESSAGE_DATE_ALREADY_EXISTS | 409 | 해당 날짜의 일상 메시지가 이미 존재합니다 |

## Email (EM)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| EM101 | VERIFICATION_CODE_EXPIRED | 400 | 인증 코드가 만료되었습니다 |
| EM102 | INVALID_VERIFICATION_CODE | 400 | 유효하지 않은 인증 코드입니다 |
| EM201 | INVALID_EMAIL_OR_PASSWORD | 401 | 이메일 또는 비밀번호가 올바르지 않습니다 |
| EM301 | EMAIL_ALREADY_EXISTS | 409 | 이미 사용 중인 이메일입니다 |
| EM401 | EMAIL_SEND_FAILED | 500 | 이메일 발송에 실패했습니다 |
| EM501 | TOO_MANY_REQUESTS | 429 | 너무 많은 요청이 발생했습니다. 잠시 후 다시 시도해주세요 (현재 반환되지 않음) |

## Event (EV)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| EV001 | EVENT_NOT_FOUND | 404 | 이벤트를 찾을 수 없습니다 |
| EV002 | EVENT_WINNER_NOT_FOUND | 404 | 이벤트 당첨자를 찾을 수 없습니다 |
| EV101 | EVENT_IMAGE_LIMIT_EXCEEDED | 400 | 이벤트 이미지는 최대 10개까지 등록할 수 있습니다 |
| EV102 | EVENT_NOT_ACTIVE | 400 | 진행 중인 이벤트가 아닙니다 |
| EV103 | EVENT_NOT_EXPIRED | 400 | 아직 종료되지 않은 이벤트입니다 |
| EV104 | INVALID_KEEP_IMAGE_URLS | 400 | 유지할 이미지 목록에 이 이벤트의 이미지가 아니거나 중복된 주소가 있습니다 |
| EV105 | PERIOD_LOCKED_AFTER_WINNER_SELECTED | 400 | 당첨자를 선정한 뒤에는 이벤트 기간을 바꿀 수 없습니다 |
| EV106 | INVALID_WINNER_MEMBER_IDS | 400 | 당첨자로 지정할 수 없는 회원 아이디가 있습니다 |
| EV107 | INVALID_EVENT_PERIOD | 400 | 이벤트 시작일은 종료일보다 늦을 수 없습니다 |
| EV108 | EVENT_TYPE_MISMATCH | 400 | 이 이벤트에서 지원하지 않는 참여 방식입니다 |
| EV109 | INVALID_EVENT_TYPE_SETTING | 400 | 이벤트 유형 설정이 올바르지 않습니다 |
| EV201 | NOT_EVENT_WINNER_OWNER | 403 | 수상 소감을 수정할 권한이 없습니다 |
| EV301 | ALREADY_PARTICIPATED | 409 | 이미 참여한 이벤트입니다 |
| EV302 | EVENT_PARTICIPATION_NOT_FOUND | 404 | 이벤트 참여 정보를 찾을 수 없습니다 |
| EV303 | PARTICIPATION_NOT_BELONG_TO_EVENT | 400 | 해당 이벤트의 참여 정보가 아닙니다 (현재 반환되지 않음) |
| EV304 | ALREADY_ATTENDED_TODAY | 409 | 오늘은 이미 출석했습니다 |
| EV401 | EMPTY_WINNERS | 400 | 당첨자 목록은 비어있을 수 없습니다 |
| EV402 | DUPLICATE_WINNER | 400 | 중복된 당첨자가 있습니다 |
| EV403 | WINNER_NOT_ANNOUNCED | 400 | 아직 당첨자가 발표되지 않았습니다 |
| EV404 | WINNER_ANNOUNCEMENT_NOT_FOUND | 404 | 이벤트 당첨자 발표 공지를 찾을 수 없습니다 |

## FanNote (FN)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| FN001 | FAN_NOTE_NOT_FOUND | 404 | 덕질노트를 찾을 수 없습니다 |
| FN002 | FAN_NOTE_PAGE_NOT_FOUND | 404 | 덕질노트 페이지를 찾을 수 없습니다 (현재 반환되지 않음) |
| FN101 | INVALID_KEEP_IMAGE_URLS | 400 | 유지할 페이지 이미지 목록에 이 덕질노트의 이미지가 아니거나 중복된 주소가 있습니다 |
| FN102 | COVER_IMAGE_CONFLICT | 400 | 새 커버 이미지와 커버 삭제를 함께 지정할 수 없습니다 |

## Feed (FD)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| FD001 | FEED_NOT_FOUND | 404 | 피드를 찾을 수 없습니다 |
| FD002 | FEED_COMMENT_NOT_FOUND | 404 | 피드 댓글을 찾을 수 없습니다 |
| FD101 | FEED_CONTENT_TOO_LONG | 400 | 피드 내용은 1000자 이하여야 합니다 |
| FD102 | FEED_IMAGE_LIMIT_EXCEEDED | 400 | 피드 이미지는 10개 이하여야 합니다 |
| FD103 | FEED_IMAGE_NOT_FOUND | 400 | 삭제할 이미지를 찾을 수 없습니다 |
| FD104 | FEED_TAG_LIMIT_EXCEEDED | 400 | 피드 태그는 7개 이하여야 합니다 |
| FD105 | FEED_COMMENT_CONTENT_TOO_LONG | 400 | 피드 댓글은 1000자 이하여야 합니다 |
| FD106 | TAG_TITLE_TOO_LONG | 400 | 태그는 20자 이하여야 합니다 |
| FD107 | TAG_INVALID_FORMAT | 400 | 태그는 한글, 영문, 숫자만 사용할 수 있습니다 |
| FD108 | IMAGE_INVALID_DIMENSIONS | 400 | 이미지 크기가 유효하지 않습니다 |
| FD109 | SEARCH_KEYWORD_EMPTY | 400 | 검색어를 입력해주세요 |
| FD110 | SEARCH_KEYWORD_TOO_LONG | 400 | 검색어는 50자 이하여야 합니다 |
| FD201 | FEED_FORBIDDEN_ACCESS | 403 | 피드에 접근할 권한이 없습니다 |
| FD202 | FEED_COMMENT_FORBIDDEN_ACCESS | 403 | 피드 댓글에 접근할 권한이 없습니다 |

## Image (IM)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| IM101 | IMAGE_FILE_EMPTY | 400 | 이미지 파일이 비어있습니다 |
| IM102 | IMAGE_FILE_TOO_LARGE | 400 | 이미지 파일 크기가 너무 큽니다 (현재 반환되지 않음) |
| IM103 | IMAGE_INVALID_FORMAT | 400 | 지원하지 않는 이미지 형식입니다 |
| IM104 | IMAGE_UNREADABLE | 400 | 이미지 파일을 읽을 수 없습니다 |
| IM105 | IMAGE_INVALID_DIMENSIONS | 400 | 이미지 크기가 유효하지 않습니다 (현재 반환되지 않음) |
| IM401 | IMAGE_SIZE_EXTRACTION_FAILED | 500 | 이미지 크기를 추출할 수 없습니다 |
| IM402 | IMAGE_UPLOAD_SERVICE_UNAVAILABLE | 503 | 이미지 업로드 서비스를 사용할 수 없습니다 |

## Like (LK)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| LK001 | LIKE_BOARD_NOT_FOUND | 404 | 즐겨찾기한 게시판을 찾을 수 없습니다 |
| LK002 | LIKE_FEED_NOT_FOUND | 404 | 좋아요한 피드를 찾을 수 없습니다 |
| LK003 | LIKE_FEED_COMMENT_NOT_FOUND | 404 | 좋아요한 피드 댓글을 찾을 수 없습니다 |
| LK004 | LIKE_DAILY_MESSAGE_COMMENT_NOT_FOUND | 404 | 좋아요한 하루 덕담 댓글을 찾을 수 없습니다 |
| LK101 | LIKE_BOARD_ALREADY_LIKED | 400 | 이미 즐겨찾기한 게시판입니다 |
| LK102 | LIKE_FEED_ALREADY_LIKED | 400 | 이미 좋아요한 피드입니다 |
| LK103 | LIKE_FEED_COMMENT_ALREADY_LIKED | 400 | 이미 좋아요한 피드 댓글입니다 |
| LK104 | LIKE_DAILY_MESSAGE_COMMENT_ALREADY_LIKED | 400 | 이미 좋아요한 하루 덕담 댓글입니다 |

## Member (MB)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| MB001 | MEMBER_NOT_FOUND | 404 | 회원을 찾을 수 없습니다 |
| MB101 | MEMBER_NICKNAME_TOO_LONG | 400 | 닉네임은 10자 이하여야 합니다 (공개 API에서는 요청 값 검증 C101이 먼저 걸러 냅니다. 도메인 방어용) |
| MB102 | MEMBER_NICKNAME_INVALID_FORMAT | 400 | 닉네임은 한글, 영문, 숫자만 사용할 수 있습니다 |
| MB103 | INVALID_CURRENT_PASSWORD | 400 | 현재 비밀번호가 일치하지 않습니다 |
| MB104 | MEMBER_ID_TOO_LONG | 400 | 아이디는 16자 이하여야 합니다 (공개 API에서는 요청 값 검증 C101이 먼저 걸러 냅니다. 도메인 방어용) |
| MB105 | MEMBER_ID_INVALID_FORMAT | 400 | 아이디는 영문과 숫자만 사용할 수 있습니다 (공개 API에서는 요청 값 검증 C101이 먼저 걸러 냅니다. 도메인 방어용) |
| MB106 | MEMBER_ID_EMPTY | 400 | 아이디를 입력해주세요 (공개 API에서는 요청 값 검증 C101이 먼저 걸러 냅니다. 도메인 방어용) |
| MB201 | PROFILE_NOT_COMPLETED | 403 | 아이디와 닉네임을 설정한 후에 이용할 수 있습니다 |
| MB301 | NICKNAME_ALREADY_EXISTS | 409 | 이미 사용 중인 닉네임입니다 |
| MB302 | MEMBER_ID_ALREADY_EXISTS | 409 | 이미 사용 중인 아이디입니다 |

## Notice (NT)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| NT001 | NOTICE_NOT_FOUND | 404 | 공지사항을 찾을 수 없습니다 (앱 공지 상세 `GET /api/v1/notices/{noticeId}`는 없는 id·0 이하 id·비공개·게시 전·삭제를 구분하지 않고 이 코드를 준다. 어드민 공지사항 API와 수정 화면도 반환한다) |

## Notification (NF)

'예약'으로 표시한 코드는 FCM 토큰·알림 설정 기능용으로 정의해 두었지만 지금은 어떤 API도 반환하지 않습니다.

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| NF001 | NOTIFICATION_NOT_FOUND | 404 | 알림을 찾을 수 없습니다 |
| NF002 | FCM_TOKEN_NOT_FOUND | 404 | FCM 토큰을 찾을 수 없습니다 (현재 반환되지 않음, 예약) |
| NF003 | NOTIFICATION_SETTING_NOT_FOUND | 404 | 알림 설정을 찾을 수 없습니다 (현재 반환되지 않음, 예약) |
| NF101 | FCM_TOKEN_INVALID | 400 | 유효하지 않은 FCM 토큰입니다 (현재 반환되지 않음, 예약) |
| NF102 | INVALID_NOTIFICATION_TYPE | 400 | 유효하지 않은 알림 타입입니다 (현재 반환되지 않음, 예약) |
| NF201 | NOTIFICATION_NOT_AUTHORIZED | 403 | 알림에 대한 권한이 없습니다 |
| NF401 | FCM_SEND_FAILED | 500 | FCM 알림 발송에 실패했습니다 (현재 반환되지 않음, 예약) |

## Preference (PR)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| PR101 | INVALID_GENRE_TYPE | 400 | 유효하지 않은 장르입니다 (현재 반환되지 않음) |
| PR102 | INVALID_GOODS_TYPE | 400 | 유효하지 않은 굿즈입니다 (현재 반환되지 않음) |
| PR103 | INVALID_MOOD_TYPE | 400 | 유효하지 않은 분위기입니다 (현재 반환되지 않음) |
| PR104 | EMPTY_PREFERENCE_LIST | 400 | 취향 목록이 비어있습니다 (현재 반환되지 않음) |

## Role (RL)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| RL001 | ROLE_NOT_FOUND | 404 | 칭호를 찾을 수 없습니다 |
| RL002 | MEMBER_ROLE_NOT_FOUND | 404 | 보유하지 않은 칭호입니다 |
| RL101 | ROLE_NAME_DUPLICATE | 400 | 이미 존재하는 칭호 이름입니다 (현재 반환되지 않음 — 칭호 이름 중복(`POST /admin/api/v1/roles`로 이미 있는 이름을 만들 때, `PUT /admin/api/v1/roles/{roleId}`로 자동 획득 조건이 아닌 칭호를 다른 칭호의 이름으로 바꿀 때)은 409 C302) |
| RL102 | ROLE_IN_USE | 400 | 사용 중인 칭호는 삭제할 수 없습니다 |
| RL103 | MEMBER_ROLE_ALREADY_EXISTS | 400 | 이미 보유한 칭호입니다 (현재 반환되지 않음) |
| RL104 | REPRESENTATIVE_ROLE_REQUIRED | 400 | 대표 칭호는 필수입니다 (현재 반환되지 않음) |
| RL105 | ROLE_NAME_IS_AWARD_CONDITION_KEY | 400 | 자동 획득 조건이 걸린 칭호는 이름을 변경하거나 삭제할 수 없습니다 |
| RL201 | MEMBER_ROLE_UNAUTHORIZED | 403 | 해당 칭호에 접근할 권한이 없습니다 |

## Report (RP)

| 코드 | 이름 | HTTP 상태 | 메시지 |
|------|------|-----------|--------|
| RP001 | REPORT_NOT_FOUND | 404 | 신고 내역을 찾을 수 없습니다 |
| RP002 | REPORT_TARGET_NOT_FOUND | 404 | 신고 대상을 찾을 수 없습니다 |
| RP101 | CANNOT_REPORT_OWN_CONTENT | 400 | 자신의 콘텐츠는 신고할 수 없습니다 |
| RP102 | REPORT_DETAIL_REQUIRED | 400 | 기타 사유는 상세 내용을 입력해주세요 |
| RP103 | REPORT_DETAIL_TOO_LONG | 400 | 상세 내용은 500자 이하여야 합니다 |
| RP104 | REPORT_STATUS_NOT_PROCESSABLE | 400 | 처리 상태는 RESOLVED 또는 REJECTED만 가능합니다 |
| RP301 | ALREADY_REPORTED | 409 | 이미 신고한 콘텐츠입니다 |
| RP302 | REPORT_ALREADY_PROCESSED | 409 | 이미 처리된 신고입니다 |

---

## API 엔드포인트

이 문서의 기준은 각 도메인의 `*ErrorCode` enum입니다. 서버에 배포된 에러 코드 목록은 다음 API로 조회할 수 있으며, 사용법은 API 문서의 "에러 코드 API" 절에 있습니다. 공통 에러의 발생 조건은 API 문서 개요의 "공통 에러" 절을 참고하세요.

- `GET /api/error-codes` - 전체 에러 코드 조회 (code 오름차순)
- `GET /api/error-codes/domains` - 도메인 키 목록 조회 (예: `dailyMessage`, `fanNote`)
- `GET /api/error-codes/{domain}` - 특정 도메인의 에러 코드 조회 (없는 도메인 키는 빈 목록)
