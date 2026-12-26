# MyKKU Backend Project Guide for Claude

## Project Overview

MyKKU는 덕질 커뮤니티 플랫폼의 백엔드 서비스입니다.

## Architecture: Clean Architecture (Hexagonal Architecture)

이 프로젝트는 **Clean Architecture (Hexagonal Architecture)**를 따릅니다. 의존성은 항상 외부에서 내부(Domain)를 향합니다.

### 아키텍처 구조

```
┌─────────────────────────────────────────────────────────────┐
│                    Adapter (Input)                          │
│  ┌─────────────────────────────────────────────────────┐   │
│  │  Web (Controller, Request/Response DTO)              │   │
│  └─────────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────┐
│                    Application Layer                         │
│  ┌─────────────────────────────────────────────────────┐   │
│  │  Port (Input)  │  UseCase  │  Port (Output)         │   │
│  │  (UseCase IF)  │  (Impl)   │  (Repository IF)       │   │
│  └─────────────────────────────────────────────────────┘   │
│  │  DTO (Command, Query, Result)                        │   │
└─────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────┐
│                    Domain Layer                              │
│  ┌─────────────────────────────────────────────────────┐   │
│  │  Domain Entity  │  Value Object                      │   │
│  └─────────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────┘
                              ▲
                              │
┌─────────────────────────────────────────────────────────────┐
│                    Adapter (Output)                          │
│  ┌─────────────────────────────────────────────────────┐   │
│  │  Persistence (JPA Entity, Repository Adapter)        │   │
│  └─────────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────┘
```

### 의존성 방향

```
Controller → UseCase (Port/Input) → Repository (Port/Output) ← RepositoryAdapter
                                           ↓
                                        Domain
```

**핵심 원칙**: 모든 의존성은 Domain을 향합니다. Domain은 외부에 의존하지 않습니다.

### 다른 도메인 기능 호출 (D20, ARCH-19)

- 다른 도메인의 기능은 **출력 포트**로 쓴다. 상대 도메인의 Repository 포트를 쓰거나, 쓰는 쪽 `application/port/output/`에 포트를 두고 상대 기능에 넘기는 위임 어댑터를 둔다
- application은 다른 도메인의 **입력 포트(`port/input`)·UseCase 구현**을 import하지 않는다. 예외는 공유 리더(`CommentResultReader`·`CommentSubtree`·`MemberRoleReader`·`RepresentativeRoleReader`)뿐이다
- 출력 포트를 빼고 도메인 간 application import에 순환을 만들지 않는다
- application은 adapter와 Spring web(`MultipartFile`·`ResponseEntity` 등)을, domain은 application·adapter·Spring·JPA를 import하지 않는다. 업로드 파일은 `image.dto.UploadFile`로 받는다
- 위 규칙은 `common/architecture/ImportRulesTest`가 검사한다. 공유 리더를 늘리려면 테스트의 허용 목록도 함께 고친다
- 위임 어댑터는 두 곳 중 하나에 둔다. 포트 이름은 `*Port`, 구현은 `*Adapter`다
  - 쓰는 쪽 `adapter/output/<상대 도메인>/` (예: `feed/adapter/output/block/FeedBlockFilterAdapter`, `auth/adapter/output/member/MemberAuthAdapter`)
  - 상대 도메인의 `adapter/input/<쓰는 도메인>/` (예: `contest/adapter/input/feed/FeedContestAdapter`, `member/adapter/input/role/RoleHolderAdapter`)
- 포트 파라미터 이름을 바꾸면 다른 도메인에 있는 구현(위임 어댑터·테스트 대역)의 override 파라미터 이름도 같은 커밋에서 맞춘다
- 공유 리더에 넘기는 전략 포트(`CommentTreeSource`)의 구현(`FeedCommentTreeSource`·`DailyMessageCommentTreeSource`)은 같은 도메인 리더가 구체 타입으로 주입하므로 `application/usecase/`에 둔다. adapter로 옮기면 application이 adapter를 import하게 된다

---

## Layer 설명

### 1. Adapter Layer (Input/Web)

- **위치**: `[domain]/adapter/input/web/`
  - Request·Response DTO도 컨트롤러와 같은 패키지에 둔다. `web/dto` 같은 하위 패키지는 만들지 않는다
- **역할**: HTTP 요청/응답 처리, API 엔드포인트 정의
- **의존성 규칙**: UseCase 인터페이스(Port/Input)에만 의존
- **금지사항**:
  - Repository나 JPA Entity에 직접 의존 불가
  - Domain 객체를 직접 반환하거나 받으면 안 됨
- **DTO 사용 규칙**:
  - Controller는 Request DTO를 받아 Command/Query로 변환
  - UseCase의 Result를 Response DTO로 변환하여 반환
- **예외**:
  - **@CurrentMember 어노테이션을 통한 Member 파라미터 수신은 허용**
  - 예: `fun createFolder(@CurrentMember member: Member, ...)`
  - **`domain/vo`의 enum은 요청·응답에 그대로 쓴다** (`@RequestParam`, Request·Response DTO 필드)
    - 예: `@RequestParam(defaultValue = "ACTIVE") status: ContestStatusFilter`, `val type: NotificationType`
    - 상수 이름이 곧 API 값이다. 상수 추가·이름 변경·삭제·선언 순서 변경은 모두 API 규약 변경이다
      - 추가도 응답을 바꿀 수 있다(예: 알림 설정 조회는 `NotificationType` 전체를 돌려주므로 상수를 더하면 응답에 새 값이 나온다)
      - 바뀌는 골든: 쿼리 파라미터는 `wire/endpoints/(app|admin).txt`, 요청 본문 필드는 `wire/schema/request.txt`, 응답 필드는 `wire/schema/response.txt`
      - 아래 '골든 변경'·'기능 PR' 규칙(승인된 규약 변경만 갱신 모드)을 따른다
    - 응답에 나가는 enum은 쓰지 않는 상수(예: `ContestStatusType.ALL`·`WINNER_SELECTING`)도 지우지 않는다
    - 별도 web enum 미러는 두지 않는다. API 값과 도메인 값을 다르게 가져가야 할 때만 web enum을 만들고 Command·Query로 바꿀 때 exhaustive `when`으로 대응시킨다
    - `common/domain/vo`의 API enum(`ContentVisibility`: 이벤트·콘테스트·게시판·덕질노트·하루 덕담 공개 상태)도 같은 규칙이다. 상수를 바꾸면 어드민 골든(`request.txt`의 생성 블록 5개(이벤트·콘테스트·게시판·덕질노트 폼, 덕담 JSON)와 PATCH 블록 5개, `response.txt`의 PATCH 블록 5개)과 `event.visibility`·`contest.visibility`·`board.visibility`·`fan_note.visibility`·`daily_message.visibility` 컬럼 길이(VARCHAR(20))를 함께 보고, 지우거나 이름을 바꾸면 아래 'Enum 컬럼 상수 삭제' 데이터 마이그레이션 규칙도 따른다. 숫자 입력이 선언 순서를 따르므로 순서(0 `PRIVATE`, 1 `TESTER_ONLY`, 2 `PUBLIC`)를 바꾸지 않는다. 선언 순서는 공개 정도이기도 하다(`ViewerScope.visibilitiesWithin`이 게시판 공개 상태 이하의 콘테스트만 고른다)
- **본인 리소스 경로**: 로그인한 회원 본인의 목록·상태를 돌려주는 새 API는 `/api/v1/members/me/<리소스>` 아래에 두고, 컨트롤러는 그 리소스 도메인의 `adapter/input/web/`에 둔다(예: `contest/adapter/input/web/MemberContestController` → `/api/v1/members/me/contests`). 기존 경로는 바꾸지 않고, 별칭·새 버전 경로는 D9 결정 전에는 더하지 않는다.
- **관리자 전용 DTO 위치**: 어드민 화면·API만 쓰는 Request·Response DTO는 `admin/dto/<도메인>/`에 둔다
  - 예: `admin/dto/contest/SetContestWinnersRequest.kt`, `admin/dto/event/CreateEventResponse.kt`
  - 앱과 어드민이 함께 쓰는 DTO(예: 당첨 공지 응답, 이미지 응답)는 도메인 `adapter/input/web/`에 둔다
  - 도메인 예외 응답 DTO(예: `InvalidWinnerMemberIdsResponse`)는 도메인 `exception/`에 두고 도메인 ExceptionHandler가 만든다
- **예시**:
  ```kotlin
  @RestController
  @RequestMapping("/api/v1/feeds")
  class FeedController(
      private val createFeedUseCase: CreateFeedUseCase,  // UseCase 인터페이스만 의존
      private val getFeedDetailUseCase: GetFeedDetailUseCase
  ) {
      @PostMapping
      fun createFeed(
          @CurrentMember member: Member,
          @RequestBody request: CreateFeedRequest
      ): ResponseEntity<ApiResponse<CreateFeedResponse>> {
          val command = request.toCommand(member)  // Request → Command 변환
          val result = createFeedUseCase.execute(command)
          return ResponseEntity.ok(ApiResponse(data = CreateFeedResponse.from(result)))
      }
  }
  ```

### 2. Application Layer (Port/UseCase)

- **위치**: `[domain]/application/`
- **역할**: 비즈니스 로직 오케스트레이션, 트랜잭션 관리

#### Port (Input) - UseCase 인터페이스
- **위치**: `[domain]/application/port/input/`
- **역할**: UseCase 인터페이스 정의
- **새 포트는 `execute(Command)`·`execute(Query)`로 만든다**: 쓰기는 Command, 읽기는 Query 하나를 받는다. 원시 파라미터(`contestId: Long`)를 받지 않는다
  - 원시 파라미터를 받는 기존 포트는 그대로 둔다. 콘테스트 6개·이벤트 8개 포트(삭제·삭제 확인 건수·수정 화면·상세·발표 공지·수상자·당첨자 선정·유형 조회)와 공개 상태를 받아야 했던 2개(`GetVisibleNoticeUseCase`·`GetContestWinnersListUseCase`), 2차에 보는 범위를 받아야 했던 7개(`ListBoardsUseCase`·`GetFanNoteListUseCase`·`GetFanNoteDetailUseCase`·`GetDailyMessagesUseCase`·`GetDailyMessageUseCase`·`GetDailyMessageCommentsUseCase`·`DeleteDailyMessageCommentUseCase`)는 Query·Command로 바꿨고, 콘테스트 피드 연결 포트 2개(`GetContestTagTitlesUseCase`·`GetFeedContestRecordsUseCase`)와 Command·Query에 `Member`를 함께 받는 이벤트 포트 3개는 그대로다
  - Command·Query는 검증 없는 data class로 둔다. 검증(`PageableValidator`, 도메인 생성 검사, 조회 실패 예외)은 지금 위치(컨트롤러·UseCase)와 순서 그대로 두고 생성자 `require`로 옮기지 않는다. 0 이하 id나 틀린 페이지 값의 응답과 에러 우선순위가 바뀐다
- **예시**:
  ```kotlin
  interface CreateFeedUseCase {
      fun execute(command: CreateFeedCommand): CreateFeedResult
  }
  ```

#### 보는 범위(`ViewerScope`)와 공개 상태
- 공지·이벤트·콘테스트·게시판·덕질노트·하루 덕담은 보는 사람에 따라 보이는 범위가 다르다. 규칙은 `common/domain/vo/ViewerScope` 한 곳에 있다(GENERAL = 공개, TESTER = 공개 + 테스터만, ADMIN = 전체). 테스터 여부는 `member.is_tester`이고 `Member.viewerScope()`로 읽는다. 비로그인은 GENERAL이다
- 피드·피드 댓글에는 공개 상태가 없다. 피드는 자기 게시판의 공개 상태를, 덕담 댓글은 덕담의 공개 상태를 따른다
  - 판정은 새 메서드로 한다(게시판 PK 조회, 댓글 → 피드 → 게시판 `LEFT JOIN` 한 문장. 게시판이 없는 고아는 보인다)
  - 피드 댓글 목록은 게시판 PK 조회 대신 숨김 게시판 id 집합(`FeedVisibilityGuard.requireNotOnHiddenBoard`)으로 판정하고, 같은 집합으로 답글 트리의 옛 교차 답글(#281 전에 부모와 다른 피드에 저장된 답글)을 답글 자신의 피드 게시판으로 거른다. 댓글 작성·수정 응답의 답글 트리는 교차 답글이 있을 때만 집합을 읽는다(`FeedCommentTreeSource.hidingCrossFeedReplies`). 교차 답글이 없으면 SQL 수가 그대로다
  - 커뮤니티 알림(`FEED_LIKE`·`FEED_COMMENT`)은 커밋 뒤 비동기로 만든다. 저장 직전에 피드의 지금 게시판 공개 상태(`FeedRepository.findBoardVisibilityById`, 피드 → 게시판 `LEFT JOIN` 한 문장)를 다시 읽어, 이벤트에 담긴 쓰기 때 공개 상태와 둘 다 받는 회원이 볼 수 있을 때만 만든다. 피드·게시판을 못 읽으면(삭제된 피드·고아) 쓰기 때 값으로만 판정한다
  - 공유 포트(`BoardRepository.findAll`·`findByIds`·`findById`, `FeedRepository.findById`·`findByIdOrThrow`·`findAllByIds`, `FeedCommentRepository.findById`)에는 조건을 넣지 않는다. 어드민·콘테스트·신고 상세가 같이 써서 거르면 폴백 값과 WARN이 생긴다
- 범위를 정하는 자리는 하나다
  - `Member`를 받는 포트(출석·응모·구글폼·피드 작성의 콘테스트 자동 참여·피드 삭제·피드 댓글 작성·수정·삭제)는 UseCase가 `member.viewerScope()`로 정한다
  - 예외: 피드 작성·수정의 게시판 판정만 Command의 `boardScope`로 받는다. 앱 컨트롤러는 `member.viewerScope()`, 어드민 공식 글은 ADMIN을 넣는다(숨긴 게시판에도 쓴다). 콘테스트 자동 참여 범위는 `boardScope`가 아니라 작성자의 `member.viewerScope()`다(두 범위를 섞지 않는다)
  - 그 밖의 앱 포트는 컨트롤러가 정해 Query의 **기본값 없는** `scope`로 넘긴다(인증 없는 조회는 `@CurrentMember(required = false)`가 없으면 GENERAL 고정)
- ADMIN은 어드민이 함께 쓰는 앱 UseCase 10곳(`ListEventsUseCase`·`GetEventWinnerAnnouncementUseCase`·`ListContestsUseCase`·`GetContestWinnerAnnouncementUseCase`·`ListBoardsUseCase`·`GetFanNoteListUseCase`·`GetFanNoteDetailUseCase`·`GetDailyMessageUseCase`·`CreateFeedUseCase`·`UpdateFeedUseCase`)을 `admin/`에서 부를 때만 쓴다. 앱 전용 포트는 `scope.requireViewer()`로 ADMIN을 거부한다. 이 검사는 UseCase 첫 줄에서 한다(저장소를 읽거나 빈 결과·고아 행으로 일찍 끝나기 전에. 데이터에 따라 건너뛰지 않게). `ViewerScope.ADMIN` 리터럴은 `admin/`·정의 파일·영속 어댑터(`*/adapter/output/persistence/`)의 ADMIN 분기에서만 쓴다. `ViewerScope.valueOf`·`entries`·`values`로 고르거나 별표 import로 쓰는 것도 같다(`common/architecture/ViewerScopeAdminRuleTest`)
- 숨김 판정은 첫 조회 바로 뒤에서 기존 not-found 코드(EV001·CN001·NT001·BO001·FD001·FD002·RP002·FN001·DM001·DM002)로 하고, 작성자 검사(FD201·FD202·DM201)·자기 글 신고(RP101)보다 먼저 한다. 목록·개수는 쿼리에서 거른다(UseCase에서 걸러 개수가 새지 않게). 앱 응답에 공개 상태·테스터 여부 필드를 더하지 않는다
  - 예외: 전체 검색은 UseCase가 이미 읽은 게시판 묶음에서 범위 밖 게시판을 뺀다(검색 SQL은 그대로)
  - 게시판을 가로지르는 목록(내 피드·즐겨찾기 게시판)은 숨김 게시판 id 집합을 먼저 읽는다. 비어 있으면 지금 쿼리 그대로, 있으면 `board_id NOT IN` 조건을 붙인다. 메모리에서 거르는 곳(수상 피드는 메모리에서 쪽을 자르므로 자르기 전에 뺀다. 수상작 상세·내 수상의 `AwardFeedReader.read`, 전체 수상자 목록의 썸네일)은 판정할 피드·썸네일을 먼저 읽고 그 뒤 집합을 읽는다(두 조회 사이에 숨긴 게시판도 거른다). 판정한 피드를 따라 거르는 값(수상작 상세·내 수상의 썸네일)은 그 뒤에 읽어도 된다
  - 덕질노트·하루 덕담 목록은 공개 상태 조건 없는 지금 쿼리(본문·개수)를 먼저 읽고, 읽은 행이 모두 보이고 그 범위에서 숨는 행이 없을 때만 그대로 쓴다. 아니면 `visibility IN` 조건 쿼리로 다시 읽는다. 숨김 확인을 먼저 하면 확인과 목록 사이에 생긴 비공개 행이 목록·개수에 나간다(READ COMMITTED이거나 트랜잭션 밖일 때). 지금 순서에서도 개수는 개수 조회와 확인 사이에 지워진 숨김 행을 셀 수 있다(본문에는 나가지 않는다)
- 공개 상태 컬럼(`event.visibility`·`contest.visibility`·`board.visibility`·`fan_note.visibility`·`daily_message.visibility`)과 `member.is_tester`는 JPA에서 `updatable = false`(테스터는 `insertable = false`도)로 두고 전용 네이티브 UPDATE로만 바꾼다. 엔티티 저장이 읽은 시점 값으로 덮어쓰지 않게 하기 위해서다

#### 칭호 활동 발행과 아웃박스 (BUG-05)
- 활동 발행(`ActivityEventPublisher.publish`)은 실제 쓰기 트랜잭션 안에서 한다. 발행 어댑터가 같은 커넥션으로 `activity_outbox`에 JDBC로 한 행을 넣고(Hibernate 세션 비경유), 커밋 뒤 칭호 처리는 그 행을 PK로 지운 경우에만 집계한다. 롤백된 요청의 행은 남지 않는다
  - 메모리 경로로 대체하는 것은 INSERT 문장 자체가 예외로 실패했을 때뿐이다(교착·잠금 대기 오류는 다시 던진다). id는 INSERT 뒤 같은 커넥션의 `LAST_INSERT_ID()`로 따로 읽고, 그 읽기가 실패하면 대체하지 않고 예외를 던진다. 행이 이미 들어갔을 수 있어서, 대체하면 커밋된 행을 재처리가 다시 세어 두 번 집계된다
  - 트랜잭션 밖(트랜잭션 동기화 없음)에서 발행하면 커밋 뒤 리스너(`AFTER_COMMIT`, `fallbackExecution` 없음)가 돌지 않아 아예 집계되지 않는다. 읽기 전용 트랜잭션이면 행 없이 지금의 메모리 경로로만 처리돼 큐 포화·종료·처리 실패 때 집계가 사라진다. 그래서 덕질노트·하루 덕담 상세 조회도 `readOnly`가 아니다. 새 발행 지점도 쓰기 트랜잭션에 둔다
  - 처리하지 못한 행은 주기 작업(`achievement.activity-outbox.*`, 기본 1분)이 같은 회원의 오래된 행부터 다시 처리한다. 소비·재처리 트랜잭션은 READ COMMITTED다
  - 아웃박스 행은 `retry-batch-size`(기본 100)행씩 읽는다. 같은 회원의 앞 행도 그 크기의 쪽으로 읽고 처리에 실패하면 더 읽지 않는다. 주기 한 번은 그 수만큼 처리하고, 맨 앞 행이 실패한 회원은 그 주기에서 빼고(`member_id NOT IN`) 다음 쪽을 이어 읽는다. 가져오기(PK 삭제)와 실패 횟수 증가는 `attempts < max-attempts` 조건이라 상한에 닿은 행은 지우지도 세지도 않는다
  - 활동 API의 SQL 수 고정 테스트는 테스트의 동기 실행기 때문에 커밋 뒤 처리(아웃박스 미처리 행 조회·PK 삭제 2문장 포함)까지 센다. 아웃박스 INSERT와 그 뒤 `LAST_INSERT_ID()` 읽기는 JDBC라 Hibernate 통계·SQL 로그에 없다
  - `ActivityType`은 `member_activity_count`·`activity_outbox` 두 곳에 STRING으로 저장한다. 아웃박스 재처리는 모든 회원의 행을 한 질의로 읽으므로 모르는 값 한 행이 재처리 전체를 멈춘다. 상수를 지우거나 이름을 바꾸는 PR은 아래 'Enum 컬럼 상수 삭제' 규칙대로 두 테이블을 함께 정리한다

#### Port (Output) - Repository 인터페이스
- **위치**: `[domain]/application/port/output/`
- **역할**: 데이터 접근 인터페이스 정의 (도메인 엔티티 기준)
- **이름**:
  - 영속 포트는 `*Repository`, 구현은 `*RepositoryAdapter`다 (예: `FeedRepository`, `LikeFeedRepository`)
  - 다른 도메인 기능(D20)·외부 시스템(OAuth·FCM)·관측을 쓰는 포트는 `*Port`, 구현은 `*Adapter`다 (예: `FeedBlockFilterPort`, `PushNotificationPort`, `SessionObservationPort`)
  - 역할 이름으로 정착한 포트(`TokenProvider`, `CommentTreeSource`, `ActivityEventPublisher`·`NotificationEventPublisher`)는 그대로 둔다
- **예시**:
  ```kotlin
  interface FeedRepository {
      fun save(feed: Feed): Feed
      fun findById(id: FeedId): Feed?
      fun findAll(pageable: Pageable): Page<Feed>
  }
  ```

#### UseCase 구현체
- **위치**: `[domain]/application/usecase/`
- **역할**: 비즈니스 로직 구현
- **의존성 규칙**: Repository Port(Output)에만 의존
- **이름**:
  - 입력 포트 하나를 구현하면 `<포트 이름>Impl`이다 (예: `CreateFeedUseCaseImpl`, `BlockFilterUseCaseImpl`)
  - **묶음 구현 허용**: 같은 도메인의 입력 포트 여러 개를 한 클래스가 구현해도 된다. 이름은 `<도메인>Service`·`<도메인>ManagementService`로 두고 쪼개지 않는다 (예: `RoleService`, `RoleManagementService`, `PreferenceService`). 클래스 기본 `@Transactional` 속성과 메서드별 덮어쓰기는 지금 그대로 둔다
  - 포트를 구현하지 않는 같은 도메인의 협력 객체는 역할 이름으로 짓는다 (예: `FeedResultAssembler`, `CommentResultReader`, `SocialMemberLoginService`)
  - 클래스 이름이 빈 이름·로거 이름이다. 이름을 바꿀 때는 `@Qualifier`·빈 이름 문자열·로그 설정·테스트가 읽는 소스 경로 문자열(예: `NotificationEventPublishSitesTest`)에 옛 이름이 없는지 확인한다
- **예시**:
  ```kotlin
  @Service
  @Transactional
  class CreateFeedUseCaseImpl(
      private val feedRepository: FeedRepository,  // Port/Output 인터페이스만 의존
      private val memberRepository: MemberRepository
  ) : CreateFeedUseCase {
      override fun execute(command: CreateFeedCommand): CreateFeedResult {
          val member = memberRepository.findById(MemberPk.of(command.memberPk))
              ?: throw FeedException.memberNotFound()
          val feed = Feed.create(command, member)
          val savedFeed = feedRepository.save(feed)
          return CreateFeedResult.from(savedFeed)
      }
  }
  ```

#### Application DTO
- **위치**: `[domain]/application/dto/`
- **종류**:
  - **Command**: 쓰기 작업 입력 (CreateFeedCommand, UpdateFeedCommand)
  - **Query**: 읽기 작업 입력 (GetFeedDetailQuery, ListFeedsQuery)
  - **Result**: UseCase 출력 (CreateFeedResult, FeedDetailResult)

### 3. Domain Layer

- **위치**: `[domain]/domain/`
- **역할**: 순수 비즈니스 로직, 핵심 도메인 모델
- **의존성 규칙**: 외부 의존성 없음 (순수 Kotlin 코드)

#### Domain Entity
- **위치**: `[domain]/domain/` 또는 `[domain]/domain/entity/`
- **역할**: 비즈니스 규칙을 포함한 도메인 모델
- **특징**: JPA 어노테이션 없음, 순수 도메인 로직만 포함
- **예시**:
  ```kotlin
  data class Feed(
      val id: FeedId,
      val title: String,
      val content: String,
      val memberPk: Long,
      val createdAt: LocalDateTime
  ) {
      companion object {
          fun create(command: CreateFeedCommand, author: Member): Feed {
              return Feed(
                  id = FeedId(0),
                  title = command.title,
                  content = command.content,
                  memberPk = author.id.value,
                  createdAt = LocalDateTime.now()
              )
          }
      }
  }
  ```

#### Value Object
- **위치**: `[domain]/domain/vo/`
- **역할**: 불변 값 객체, 도메인 개념의 명시적 표현
- **예시**:
  ```kotlin
  @JvmInline
  value class FeedId(val value: Long) {
      companion object {
          fun of(value: Long): FeedId = FeedId(value)
      }
  }

  @JvmInline
  value class MemberPk(val value: Long) {
      companion object {
          fun of(value: Long): MemberPk = MemberPk(value)
      }
  }
  ```

#### 영속 객체 ID 규칙
- 저장·조회된 객체의 id를 꺼낼 때 `id!!`를 쓰지 않는다
  - 도메인 id가 nullable(`XxxId?`)인 엔티티는 `requireId()`로 꺼낸다
  - JPA 엔티티의 `id: Long?`(`toDomain()`, 연관 엔티티 id)은 `requirePersistedId(id, "XxxJpaEntity")`로 꺼낸다
  - 둘 다 BaseException이 아닌 IllegalStateException을 던진다. 응답은 지금의 `!!`(NullPointerException)와 같은 500 C402다
- id를 꺼내는 시점은 그대로 둔다. 저장(save) 결과나 조회 결과에서만 꺼낸다
- 아직 저장하지 않은 객체를 나타내는 방식(nullable id 또는 `XxxId(0)` 센티널)은 엔티티마다 지금 방식을 따른다. 바꾸려면 0·음수 id 응답을 함께 정한다
- Id value class는 검증 없는 `of()` 팩토리를 둔다. 양수 검증(`init { require(value > 0) }`)을 더하거나 빼지 않는다. 0·음수 id 응답이 바뀐다(예: GET /api/v1/feeds/0은 404 FD001인데 `FeedId`에 검증을 더하면 500 C402가 된다)
  - 검증이 있는 `NotificationId`·`ReportId`를 클라이언트가 보낸 id로 만드는 유스케이스는 VO를 만들기 전 첫 줄에서 0 이하 id를 없는 id와 같은 에러로 막는다(알림 읽음·삭제 404 NF001, 어드민 신고 상세·처리 404 RP001)

### 4. Adapter Layer (Output/Persistence)

- **위치**: `[domain]/adapter/output/persistence/`
- **역할**: Repository Port 구현, JPA 영속성 처리

#### JPA Entity
- **위치**: `[domain]/adapter/output/persistence/entity/`
- **역할**: JPA 영속성 전용 엔티티
- **특징**: JPA 어노테이션 포함, Domain Entity와 분리
- **예시**:
  ```kotlin
  @Entity
  @Table(name = "feed")
  class FeedJpaEntity(
      @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
      val id: Long = 0,
      val title: String,
      val content: String,
      @Column(name = "member_id")
      val memberId: Long,
      val createdAt: LocalDateTime
  ) : BaseJpaEntity() {
      fun toDomain(): Feed = Feed(
          id = FeedId(id),
          title = title,
          content = content,
          memberPk = memberId,
          createdAt = createdAt
      )

      companion object {
          fun from(feed: Feed): FeedJpaEntity = FeedJpaEntity(
              id = feed.id.value,
              title = feed.title,
              content = feed.content,
              memberId = feed.memberPk,
              createdAt = feed.createdAt
          )
      }
  }
  ```

#### Repository Adapter
- **위치**: `[domain]/adapter/output/persistence/`
- **이름**: `*RepositoryAdapter` (영속 포트 `*Repository`의 구현)
- **역할**: Repository Port 구현, JPA Entity ↔ Domain Entity 변환
- **예시**:
  ```kotlin
  @Repository
  class FeedRepositoryAdapter(
      private val feedJpaRepository: FeedJpaRepository
  ) : FeedRepository {
      override fun save(feed: Feed): Feed {
          val entity = FeedJpaEntity.from(feed)
          return feedJpaRepository.save(entity).toDomain()
      }

      override fun findById(id: FeedId): Feed? {
          return feedJpaRepository.findById(id.value).orElse(null)?.toDomain()
      }
  }
  ```

#### JPA Repository
- **위치**: `[domain]/adapter/output/persistence/repository/`
- **역할**: Spring Data JPA 인터페이스
- **예시**:
  ```kotlin
  interface FeedJpaRepository : JpaRepository<FeedJpaEntity, Long> {
      fun findByMemberId(memberId: Long): List<FeedJpaEntity>
  }
  ```

#### 영속이 아닌 출력 어댑터
- **위치**: `[domain]/adapter/output/<대상>/`, 이름은 `*Adapter`
  - 대상은 다른 도메인(`block`·`member`), 외부 시스템(`oauth`·`push`·`token`), `observation`, `event`다
  - 예: `auth/adapter/output/token/JwtTokenProviderAdapter`, `notification/adapter/output/push/FcmPushNotificationAdapter`
- `adapter/output/persistence/`에는 JPA를 쓰는 어댑터만 둔다

---

## JPA Entity Relationship Rules

### OneToMany 관계 사용 금지
- **절대 OneToMany 관계를 사용하지 마세요**
- 부모 엔티티에서 자식 컬렉션을 관리하는 것은 성능 및 메모리 문제를 야기할 수 있습니다
- 대신 다음 패턴을 사용하세요:
  - 자식 엔티티에서 ManyToOne 관계만 사용
  - 부모 엔티티의 자식들이 필요한 경우, 별도의 Repository 메서드로 조회
  - UseCase 계층에서 부모와 자식을 각각 조회하여 조합

```kotlin
// ❌ 잘못된 예시 - OneToMany 사용
@Entity
class FanNoteJpaEntity {
    @OneToMany(mappedBy = "fanNote")
    val pages: List<FanNotePageJpaEntity> = mutableListOf()
}

// ✅ 올바른 예시 - ManyToOne만 사용
@Entity
class FanNotePageJpaEntity {
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fan_note_id")
    var fanNote: FanNoteJpaEntity? = null
}

// UseCase에서 별도 조회
class GetFanNoteDetailUseCaseImpl(
    private val fanNoteRepository: FanNoteRepository,
    private val fanNotePageRepository: FanNotePageRepository
) : GetFanNoteDetailUseCase {
    override fun execute(query: GetFanNoteDetailQuery): FanNoteDetailResult {
        val fanNote = fanNoteRepository.findById(query.fanNoteId)
        val pages = fanNotePageRepository.findByFanNoteId(query.fanNoteId)
        return FanNoteDetailResult.from(fanNote, pages)
    }
}
```

### OSIV 끔 (ARCH-02)
- 운영(`application-dev.yml`)과 기본 테스트(`src/test/resources/application-test.yml`)는 `spring.jpa.open-in-view: false`다. 영속성 컨텍스트는 트랜잭션 범위다. `@CurrentMember`가 요청 시작에 읽은 회원은 유스케이스 트랜잭션의 1차 캐시에 없으므로, 같은 회원을 다시 읽으면 SELECT가 나가고 그 트랜잭션이 처음 DB를 읽은 시점(REPEATABLE READ 스냅샷)의 값을 읽는다
- 회원 행을 고치는 유스케이스는 `@CurrentMember` 회원을 그대로 `save`하지 않는다. `saveOnLatest`(요청 값으로 검사한 뒤 트랜잭션 안에서 다시 읽은 회원에 같은 변경을 적용해 저장)나 컬럼 전용 UPDATE(`updatePassword`·`assignRole` 등)를 쓴다. `MemberJpaEntity`는 `@DynamicUpdate`라 바꾼 컬럼만 UPDATE하고, `role_id`는 `updatable = false`라 대표 칭호 쿼리로만 바뀐다 (BUG-27)
- 컨트롤러·뷰·리졸버·리스너는 JPA 엔티티를 받지 않는다. 트랜잭션 밖에서 지연 연관의 id 밖의 값을 읽으면 `LazyInitializationException`(500 C402)이다
- `OpenEntityManagerInViewConfig`(켬일 때 email-auth 경로 제외)는 속성 줄이 빠질 때의 안전판으로 둔다. 켬 배선을 고정하는 테스트만 `@TestPropertySource(properties = ["spring.jpa.open-in-view=true"])`로 켜고, 그 클래스는 `build.gradle.kts`의 `osivOnWiringTests`에 있어야 한다(`osivOffTest`에서 빠진다). `OpenEntityManagerInViewDisabledTest`가 두 설정 파일의 값을 검사한다

### Enum 컬럼 상수 삭제 시 데이터 마이그레이션 필수
- `@Enumerated(EnumType.STRING)`으로 저장하는 enum의 상수를 지우거나 이름을 바꾸는 PR은 그 값이 남은 행을 정리하는 데이터 마이그레이션을 함께 둔다
  - 모르는 값이 한 행만 있어도 그 행을 읽는 조회 전체가 500 C402가 된다 (BUG-40: `notification_setting`의 옛 알림 타입, `report.reason`의 `OFF_TOPIC`)
  - 배포 전에 운영 DB에서 그 컬럼의 값별 `GROUP BY` 개수를 읽기 전용으로 확인해 PR 본문에 적는다
  - 0건이라 마이그레이션 없이 그 결과만 적어도 되는 것은 실행 중인 어떤 코드도 그 값을 쓸 수 없을 때뿐이다. 지금 도는 버전이 그 값을 쓸 수 있으면 확인한 뒤에도 행이 생긴다 (예: `ManageNotificationSettingUseCaseImpl.getOrCreateSettings`는 설정을 읽을 때 빠진 `NotificationType` 값을 모두 넣는다. 확인 때 0건이어도 배포 전에 옛 버전이 그 값을 넣으면 새 버전은 그 회원의 설정을 읽지 못한다)
  - 실행 중인 코드가 그 값을 쓸 수 있으면 0건이어도 멱등 마이그레이션(그 값의 행을 지우거나 바꾸는 `DELETE`·`UPDATE … WHERE`)을 두고, 그 값을 쓰는 옛 버전이 모두 멈춘 뒤에 돌게 한다. 옛 버전과 새 버전이 함께 도는 배포면 옛 버전이 멈춘 뒤 같은 멱등 SQL을 다음 버전 번호의 마이그레이션으로 한 번 더 둔다 (Flyway 버전 마이그레이션은 한 번만 돈다)
  - 정리하면 그 행이 있는 회원의 응답이 바뀌므로 승인된 규약 변경으로 진행한다 (이미 상수를 지워 남은 행은 500 → 200, 새로 지우거나 이름을 바꾸는 값은 그 값이 응답에서 빠지거나 바뀐다)

### `member.provider` ENUM 컬럼 (MAINT-62)
- DB ENUM 컬럼은 `member.provider`(V1·V4) 하나뿐이다. 다른 `@Enumerated(STRING)` 컬럼은 모두 VARCHAR라 허용 값 목록을 바꿀 필요가 없다. 다만 새 상수 이름이 배포된 컬럼 길이 안에 드는지 확인하고, 넘으면 같은 PR에 컬럼을 넓히는 마이그레이션을 둔다 (예: `DAILY_MESSAGE_COMMENT`가 `report.target_type` 20자를 넘어 V32로 넓혔다). `SocialProvider`는 다르다
- `SocialProvider`에 상수를 더하는 PR은 같은 PR에 `ALTER TABLE member MODIFY COLUMN provider ENUM(<기존 값 순서 그대로>, <새 값>) NULL` 마이그레이션을 둔다. 빠뜨리면 그 provider의 첫 가입 INSERT가 strict 모드에서 1265(Data truncated)로 실패한다
  - 새 값은 목록 끝에만 붙인다. 기존 값의 순서를 바꾸거나 중간에 끼우면 ENUM 내부 번호가 바뀌어 테이블을 다시 쓰고, `uk_member_provider_social_id`(V49, V38의 비유니크 인덱스를 UNIQUE로 바꾼 것)도 다시 만든다
  - NULL 허용을 유지하고 DEFAULT·CHECK를 더하지 않는다. 문자셋·콜레이션은 지금 컬럼 그대로 둔다
  - 상수 이름을 바꾸거나 지우는 것은 위 'Enum 컬럼 상수 삭제' 규칙과 승인된 규약 변경을 따른다 (응답의 provider 값이 바뀐다)
  - 이름 바꾸기는 세 단계로 한다. ① ENUM에 새 이름을 끝에 더해 두 이름을 모두 허용한다 ② 옛 이름을 쓰는 코드가 모두 멈춘 뒤 `UPDATE … SET provider = <새 이름> WHERE provider = <옛 이름>`으로 행을 옮긴다(①과 ② 사이에 옛 코드와 새 코드가 서로 못 찾아 같은 계정의 행이 두 이름으로 따로 생길 수 있다. `uk_member_provider_social_id` 때문에 그런 계정이 있으면 UPDATE 전체가 1062로 실패하므로, 먼저 두 이름에 같은 `social_id`가 함께 있는 계정을 읽기 전용으로 세고 있으면 합칠 방법을 승인된 변경으로 정한다) ③ 옛 이름이 0건임을 확인하고 ENUM에서 뺀다. 먼저 ENUM을 좁히면 옛 이름 행 때문에 ALTER가 실패하고, 새 이름을 더하기 전에는 UPDATE가 거부된다
- `SocialProviderPersistenceTest`가 컬럼의 ENUM 값 목록이 `SocialProvider.entries` 이름·순서와 같은지, 모든 상수와 NULL이 저장·조회되는지 검사한다. 상수만 더하고 마이그레이션을 빠뜨리면 이 테스트가 실패한다

### 마이그레이션 작성 규칙 (OPS-22)
- 이미 적용된 `V*__*.sql` 파일은 고치지 않는다. 바꿀 것은 다음 번호의 새 파일로 둔다. 번호는 머지 직전 develop의 최신 번호 다음으로 정한다
- 새 NOT NULL 컬럼은 DEFAULT를 주거나, NULL 허용으로 더한 뒤 `UPDATE`로 채우고 `NOT NULL`로 바꾼다
- 기존 컬럼을 NOT NULL로 바꿀 때는 DEFAULT만으로 부족하다. 이미 저장된 NULL은 DEFAULT로 바뀌지 않아 strict 모드에서 ALTER가 실패하고 Flyway 기동이 막힌다. ① 새 NULL을 쓰는 경로를 먼저 막아 배포하고 ② 운영 DB에서 NULL 행 수를 읽기 전용으로 세어 PR 본문에 적고 ③ 남은 NULL을 채운 뒤(채우는 것이 응답을 바꾸면 승인된 규약 변경) 0건을 확인하고 ALTER한다
- 타입을 바꾸거나 테이블·컬럼을 나눌 때는 기존 행을 옮기는 이관 SQL을 같은 마이그레이션에 둔다. 백필 없이 컬럼만 더하면 기존 행에 빈 값(`''`)이나 NULL이 남는다 (V9·V10·V18)
- `MODIFY COLUMN`은 `SHOW CREATE TABLE`에 나온 지금 컬럼 정의 전체를 출발점으로 삼고 바꿀 속성만 고친다. 타입·길이·NULL 여부·DEFAULT·CHARACTER SET·COLLATE·`AUTO_INCREMENT`·`ON UPDATE`·COMMENT 중 빠뜨린 속성은 사라지거나 테이블 기본값으로 바뀐다 (예: `member.id`의 AUTO_INCREMENT, 취향 테이블 `updated_at`의 ON UPDATE)
- `SET FOREIGN_KEY_CHECKS = 0`을 쓰면 다시 1로 돌리고, 그 뒤에 고아 행이 없는지 확인하는 정합성 쿼리(`LEFT JOIN … WHERE 자식.FK IS NOT NULL AND 부모.id IS NULL` 개수. 탈퇴 뒤 `feed.member_id`처럼 FK가 NULL인 행은 정상이라 세지 않는다)를 PR 본문에 적는다
- 컬럼·테이블 DROP은 그 매핑을 지운 배포가 운영에서 안정된 뒤 다른 배포에 싣는다. 한 배포에 넣으면 롤백한 이전 이미지가 validate에서 실패한다
  - DEFAULT 없는 NOT NULL 컬럼은 매핑을 지우기 전에 DEFAULT를 주거나 NULL 허용으로 바꾸는 준비 마이그레이션을 먼저 배포한다. 그러지 않으면 validate는 통과해도 그 컬럼을 빼고 쓰는 INSERT가 strict 모드에서 모두 실패한다 (예: V18 `contest.thumbnail_url`)
- 마이그레이션 PR 본문에는 사전 점검 SELECT와 그 결과(읽기 전용), 적용 순서, 되돌릴 수 없는 변경인지를 적는다

---

## Directory Structure

```
src/main/kotlin/com/example/mykku/
├── [domain]/
│   ├── adapter/
│   │   ├── input/
│   │   │   ├── web/                        # *Controller.kt, Request/Response DTO (web/dto 하위 패키지 없음)
│   │   │   ├── <쓰는 도메인>/               # 다른 도메인의 출력 포트를 구현하는 위임 어댑터 (일부 도메인)
│   │   │   └── scheduler/                  # 주기 작업(@Scheduled)이 입력 포트를 부르는 어댑터 (achievement)
│   │   └── output/
│   │       ├── persistence/
│   │       │   ├── entity/                 # JPA Entity
│   │       │   ├── repository/             # *JpaRepository.kt (Spring Data JPA)
│   │       │   └── *RepositoryAdapter.kt   # 영속 포트(*Repository) 구현체
│   │       └── <대상>/                     # 영속이 아닌 *Adapter (block·member·oauth·push·token·observation·event)
│   ├── application/
│   │   ├── dto/                            # Command/Query/Result DTO
│   │   ├── event/                          # 애플리케이션 이벤트·리스너 (achievement·notification)
│   │   ├── util/                           # 도메인 전용 도우미 (notification, 일부 도메인)
│   │   ├── port/
│   │   │   ├── input/                      # UseCase 인터페이스
│   │   │   └── output/                     # 출력 포트 (*Repository·*Port)
│   │   └── usecase/                        # *UseCaseImpl, 묶음 구현 *Service, 같은 도메인 협력 객체
│   ├── domain/
│   │   ├── entity/                         # 도메인 엔티티 (엔티티가 없는 achievement에는 없다)
│   │   ├── vo/                             # Value Object, 도메인 enum
│   │   └── *.kt                            # entity·vo로 나누지 않은 도메인 모델 (예: achievement의 TitleThreshold)
│   ├── policy/                             # 입력 한도 상수 (예: FeedLimits, 일부 도메인)
│   ├── config/                             # 도메인 설정·인자 해석 (예: auth의 JwtProperties·@CurrentMember, 일부 도메인)
│   └── exception/                          # 도메인별 예외
├── comment/                                # 피드·하루덕담 댓글 공통 (공유 리더·포트)
├── search/                                 # 검색 API (adapter/input/web만)
├── admin/                                  # Admin 모듈 (기존 구조 유지)
│   ├── config/                             # 어드민 보안·CSP 설정
│   ├── controller/                         # 어드민 화면·API 컨트롤러
│   ├── dto/<domain>/                       # 관리자 전용 Request/Response DTO
│   ├── exception/                          # AdminExceptionHandler(basePackages = admin)
│   └── service/                            # 어드민 화면용 서비스
├── common/
│   ├── adapter/                            # 공통 컨트롤러(input/web)·영속 기반(persistence: BaseJpaEntity 등)
│   ├── domain/                             # 공통 도메인 규칙 (PersistedId 등)
│   ├── dto/                                # ApiResponse 등 공통 응답
│   ├── exception/                          # 공통 예외 처리 구조
│   ├── logging/ · observation/ · redis/ · time/ · web/   # 요청 로그·관측·Redis·시계·요청 헤더 도우미
│   └── util/                               # 공통 유틸리티
├── config/                                 # 설정 클래스
├── email/                                  # 이메일 모듈 (기존 구조 유지)
└── image/                                  # 이미지 업로드
```

---

## Testing Guidelines

### 테스트 위치 및 작성 규칙

#### 1. ControllerTest (통합 테스트)
- **위치**: `src/test/kotlin/com/example/mykku/[domain]/adapter/input/web/`
- **상속**: `BaseControllerTest`를 상속
- **목적**: API 엔드포인트 통합 테스트
- **필수 요소**:
  - RestAssured 기반 테스트
  - 실제 HTTP 요청/응답 검증
  - 인증/인가 시나리오 테스트

#### 2. DocumentTest (API 문서화)
- **위치**: `src/test/kotlin/com/example/mykku/[domain]/adapter/input/web/`
- **상속**: `BaseDocumentTest`를 상속
- **목적**: RestDocs 스니펫 생성 (Asciidoctor로 `index.html` 문서 빌드)
- **필수 요소**:
  - `@MockitoBean`으로 UseCase Mock
  - `document("<prefix>", <상태코드 | "ERROR_CODE">)` 메서드로 스니펫 생성 → `build/generated-snippets/<prefix>/<code>/`
  - `request()`, `response()` DSL(`ApiRequestConfig`)로 파라미터·필드 설명
- **요청 작성 (MockMvc)**: ``mockMvc.perform(<요청>).andDo(documentFilter).andExpect(status().`is`(<상태>))`` 꼴로 쓴다. `documentFilter`는 `document(...).request(...).response(...).build()`이고, `mockMvc`는 `BaseDocumentTest`가 테스트마다 서버의 필터 빈과 DispatcherServlet 설정으로 만든다
  - `MockMvcRestDocumentation.document()`를 직접 부르지 않고 `document()` 빌더를 쓴다 (`DocumentCallSites`가 리터럴 두 인자가 아닌 `document(` 호출을 잡는다)
  - 요청은 `RestDocumentationRequestBuilders`의 `get`·`post`·`put`·`patch`·`delete`·`multipart`에 경로 변수 템플릿(`"/api/v1/feeds/{feedId}", feedId`)으로 만든다
  - 인증 헤더는 `header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)`. Content-Type은 `.contentType()`이 아니라 다른 헤더 뒤에 `header(HttpHeaders.CONTENT_TYPE, ...)`로 넣는다 (`.contentType()`은 헤더 맨 앞에 들어가 http-request 스니펫의 헤더 순서가 바뀐다)
  - 요청 charset은 문서에 적을 때만 Content-Type 헤더 값으로 보낸다. `.characterEncoding()`·`.with(...)` 후처리기로 바꾸지 않는다 (앞의 것은 Content-Type에 `;charset=`이 붙고, 뒤의 것은 `docs/OriginalRequestEncoding`이 교환 뒤 되돌린다)
  - GET이 아닌 요청에 파라미터(`queryParam`·`param`)를 넣으면 본문이 없어도 Content-Type을 넣는다 (없으면 REST Docs가 `application/x-www-form-urlencoded` Content-Type을 지어 적고, 쿼리 문자열에 없는 파라미터는 폼 본문으로도 적는다). 그 밖의 Content-Type 유무는 앱이 실제로 보내는 모양을 따르고(파라미터도 본문도 없으면 없어도 된다), 기존 테스트의 Content-Type 유무는 스니펫 골든이 고정하므로 바꾸지 않는다
  - 쿼리는 `queryParam`으로 넣는다 (`param`은 공백을 `+`로 적는다). 값에 `+`가 있으면 그대로 넣지 않는다 (MockMvc는 `+`를 그대로 보내 서버가 `+`를 받지만, 문서의 URL을 받은 Tomcat은 공백으로 푼다. `%2B`로 인코딩한 URI를 넘기거나 예시 값을 바꾼다)
  - multipart: 파트는 `.file(MockMultipartFile(...))`로만 만든다 (파일 이름이 있는 `.part(MockPart)`는 파트가 두 번 적힌다). JSON 파트는 `MockMultipartFile(name, "file", "application/json", bytes)`, PATCH는 `MockMvcRequestBuilders.multipart(HttpMethod.PATCH, ...)`. http-request·curl 스니펫의 multipart 모양(다른 헤더 뒤의 `multipart/form-data; boundary="…"`, 본문 없음)은 `docs/QuotedBoundaryMultipartRequest`가 REST Assured 시절 그대로 적는다
  - `@Transactional`을 달지 않는다 (MockMvc 요청은 테스트 스레드에서 돌아 테스트 트랜잭션에 합류한다. `BaseDocumentTest`가 `@BeforeEach`에서 막는다)
  - MockMvc는 Tomcat을 거치지 않는다. Tomcat 단계 동작(응답 압축·세션 쿠키 같은 응답 헤더, `sendError`·`/error`, multipart 파싱·크기 제한, `getWriter`로 쓴 응답의 기본 문자셋 — Tomcat은 ISO-8859-1, 문서 테스트는 UTF-8)과 요청 기본 로캘(MockMvc는 `Locale.ENGLISH`)에 기대는 응답은 문서 테스트에서 재현되지 않으므로 `BaseControllerTest` 계열 실서버 테스트로 검증한다. 비동기 응답은 `asyncDispatch`로 받은 결과를 문서화한다
  - 실패한 테스트만 요청·응답을 `MockMvcResultHandlers.print` 형식으로 출력한다
- **문서(adoc) 반영 필수**:
  - 진입점: `src/docs/asciidoc/index.adoc` (`==` 그룹 헤딩과 문서 속성 담당), API 본문은 `src/docs/asciidoc/api/<도메인>.adoc` partial
  - API 제목·설명은 테스트가 아니라 partial의 `===` 섹션에 작성
  - 성공 케이스: `operation::<prefix>/<status>[snippets='...']` (실제 생성된 스니펫만 나열)
  - 에러 케이스: `==== 에러 응답` 아래 `include::{snippets}/<prefix>/<ERROR_CODE>/http-response.adoc[]`, 블록 제목은 ``.`ERROR_CODE` · HTTP상태 · 코드 — 발생 조건`` 형식
  - 공통 에러(AU201, C101, C103/C104, C106, C402)는 `index.adoc`의 공통 에러 섹션에서만 다루고 API별로 반복하지 않음
    - 예외: API별 발생 조건·검증 message 예시를 보여 주는 공통 코드 블록은 그 API의 `==== 에러 응답`에 둘 수 있음 (예: 피드 작성·프로필 수정의 `C101` 검증 message 예시 블록, API마다 발생 조건을 적은 기존 `C302` 블록. `C302`도 `index.adoc` 공통 에러 표의 코드)
  - ENUM 필드는 모든 허용/반환 값과 의미를 `설명 (VALUE: 의미, ...)` 형식으로 기재 (라벨 프로퍼티가 있으면 `entries.joinToString`으로 생성)
  - null이 될 수 있는 응답 필드는 `.optional()` + null 조건 기재, 선택 인증 API는 `OPTIONAL_AUTH_HEADER_DESCRIPTOR` 사용
  - 없는 스니펫/파일을 참조하면 `asciidoctor` 태스크가 실패함 (`./gradlew asciidoctor`로 확인, 결과: `build/docs/asciidoc/index.html`, 배포 경로: `/docs/index.html`)
- **스니펫 계약 골든**: `document()`로 만든 스니펫은 테스트가 끝나면 `src/test/resources/contract/{wire,docs}/snippets/<식별자>/` 골든과 비교된다 (아래 4. ContractTest)
  - 목 결과·요청 예시의 시각은 `docs/DocumentFixtureTime`(`NOW`·`NOW_MICROS`·`NOW_SECONDS`·`TODAY`)을 쓰고 `now()`를 쓰지 않는다
  - 기존 예시 값(목 결과·요청 예시)과 `document()` 식별자는 바꾸지 않는다. 설명 문구는 바꿔도 된다
  - 새 식별자는 골든이 없어 '[새 계약 대상]'으로 실패한다. 0단계 PR이나 운영 코드를 바꾸기 전 커밋에서만 갱신 모드로 골든을 만든다 (기능 PR은 아래 4. ContractTest의 '기능 PR' 항목을 따른다)
- **참고**: Admin API (`/admin/**`)는 Document 테스트 작성하지 않음

#### 3. UseCaseTest (단위 테스트)
- **위치**: 필요시 작성
- **어노테이션**: `@ExtendWith(MockitoExtension::class)`
- **목적**: 비즈니스 로직 테스트
- **필수 요소**:
  - `@Mock` Repository Port 주입
  - `@InjectMocks` UseCase 주입
  - 정상 케이스와 예외 케이스 테스트

#### 4. ContractTest (API 계약 골든)
- **위치**: `src/test/kotlin/com/example/mykku/contract/` (예외: 위 1~3처럼 도메인 패키지에 두지 않고 `contract/` 패키지에 둔다)
- **목적**: 앱이 받는 HTTP 규약(상태·헤더·본문·에러 코드 목록)을 `src/test/resources/contract/`의 골든 파일과 바이트 단위로 비교해 고정
  - 비교 전에 하는 일은 다음뿐이다: CRLF→LF, RestAssured multipart boundary 마스킹, 선언한 PageImpl 키 순서 정규화·마스크 경로, docs 등급의 설명 열 제외, `HttpSnapshot`의 전송 계층 헤더(Date·Keep-Alive·Connection·Transfer-Encoding·Content-Length) 제외·헤더 이름순 정렬·X-Request-ID 생성값 토큰화, JSON 본문 pretty 출력(원문이 compact 정규형인지 먼저 검사)
  - REST Docs 스니펫에는 `RestDocumentationFilterBuilder`가 지우는 응답 헤더(Date, Cache-Control, X-Request-ID 등)가 없으므로 스니펫 골든은 그 헤더 변화를 잡지 못한다
  - P00c 골든은 여기에 더해 다음만 한다. `wire/errors/framework-mapping.txt`는 `handlerExceptionResolver`가 쓴 상태·Content-Type·본문을 그대로 한 줄에 쓴다(P00a `wire/error-codes/responses.txt`와 같은 형식). `wire/matrix/*`는 정규형 검사를 거친 JSON 본문을 compact 한 줄로 쓰고, JSON이 아닌 본문은 `\`·CR·LF를 이스케이프하고, 없는 Content-Type·본문은 `-`로 쓰고, 선택 인증 줄이 같은 엔드포인트의 익명 응답과 상태·Content-Type·본문이 같으면 `= none`으로 쓴다. `wire/headers/response-headers.txt`는 헤더 값 대신 상태, 전송 계층 헤더를 뺀 헤더 이름(대소문자 무시 이름순, 중복 유지), Content-Type 값, X-Request-ID 규칙(없음·보낸 값 그대로·생성값·보낸 값 대신 생성값, 보낸 값을 바꿔 돌려주면 그 값), 세션 ID만 `<SESSION:32HEX>`로 가린 Set-Cookie를 남긴다
- **예외**: 응답 message 문자열 자체가 규약이므로 문자열 비교가 목적이다. 아래 'ErrorCode Enum 사용 필수' 규칙을 적용하지 않는다
- **상속**: Spring 컨텍스트가 필요한 계약 테스트는 `BaseControllerTest`·`BaseDocumentTest`를 그대로 상속한다 (`@MockitoBean`·`@Import`를 더해 새 Spring 컨텍스트를 만들지 않는다). Spring 없이 골든을 쓰는 테스트는 `@ExtendWith(ContractManifestExtension::class)`를 단다
- **골든 변경**: `contract/wire/**`·`contract/fixtures/**`의 기존 파일은 고치지 않는다. `contract/docs/**`는 wire 변경이 0인 문서 PR에서만 바꾼다. 승인된 규약 변경만 로컬에서 `./gradlew clean test -Pcontract.update=true`로 갱신한다 (CI에서는 갱신하면 실패) (기능 PR은 바로 아래 '기능 PR' 항목을 따른다)
- **기능 PR**: 앱과 합의한 새 엔드포인트·에러 코드·필드를 더하는 PR은 운영 코드 커밋 뒤 별도 커밋에서 갱신 모드로 골든을 만든다.
  - 새 식별자의 wire·docs 스니펫 골든은 이 커밋에서 추가할 수 있다.
  - 기존 집계 골든은 새 줄·새 블록·새 원소 추가만 허용한다. 대상은 `wire/endpoints/(app|admin).txt`, `wire/schema/(response|request).txt`, `wire/matrix/*.txt`, `wire/error-codes/(list.http|by-domain-event.http|responses.txt)`, `wire/snippets/error-code/list/200/http-response.adoc`이다.
  - 기존 블록 안 줄 삽입은 PR 본문에 승인 블록으로 적은 것만 허용한다.
  - 그 밖의 기존 contract 파일은 바이트 그대로다.
  - 골든 커밋 뒤 깨끗한 작업 트리에서 추가만 검사(`scripts/contract-additive-check.sh`)를 돌린다. 그 결과와 승인 결정 번호, 바뀐 골든 목록을 PR 본문 맨 위에 적는다.
- **MANIFEST**: `contract/MANIFEST.sha256`의 해시 줄은 손으로 고치지 않는다. 갱신 모드가 끝날 때 그 실행이 쓰거나 지운 골든, 테스트가 읽은 픽스처, 새 파일의 해시를 다시 쓰고, 디스크에서 사라진 파일의 줄은 뺀다(지운 사실은 git diff로 리뷰한다). 손으로 고친 다른 파일은 기록이 그대로라 `GoldenManifestTest`가 잡는다
  - 손으로 고치는 유일한 줄은 첫 줄 `base`다. 기존 골든을 바꾸는 승인된 PR이 그 PR이 기반한 develop 커밋으로 고친다
  - 골든은 `ContractGolden.DEFAULT`·`SnippetGolden.DEFAULT`·`HttpSnapshot.verify`로만 쓴다
- **새 골든 디렉터리**: 골든 파일 목록이 테스트가 비교하는 목록과 같은지 보는 완전성 테스트를 함께 둔다 (예: `SnippetGoldenCoverageTest`, `ErrorCodeGoldenCoverageTest`)
  - 여러 PR이 함께 쓰는 `wire/gray-zone/`은 파일 이름 접두(`framework-`·`matrix-` 등)로 소유를 나누고, 각 완전성 테스트는 자기 접두 파일만 본다
- 주석 금지·메서드 15줄·들여쓰기 2단계 규칙은 계약 테스트에도 적용한다

#### 5. 병렬 실행 (Gradle fork)
- `test`는 테스트 JVM(fork) 여러 개에 클래스를 나눠 돌린다. 기본 fork 수는 `CPU 수 / 2`를 슬롯 수의 절반(7)으로 제한한 값이다(CI 4 vCPU는 2: 4코어 측정에서 가장 빨랐다. 상한 7은 기본값 빌드 둘이 한 MySQL의 슬롯 15개를 나눠 쓰는 값). `-PtestForks=N`(1~15)으로 바꾸고, 실제 fork 수는 `--max-workers`(기본 CPU 수)를 넘지 않는다. `-Pcontract.update=true`는 항상 fork 1개로 돌고, 두 번째 테스트 JVM은 `ContractUpdateLock`(`.gradle/contract-update.lock`)에서 계약 오류로 바로 실패한다
- 모든 Spring 테스트 컨텍스트는 fork 커스터마이저(`config/fork/`, `src/test/resources/META-INF/spring.factories`)를 거친다. `spring.datasource.url`이 `jdbc:mysql://<호스트>/<DB>` 형식이면 JVM마다 MySQL `GET_LOCK`으로 슬롯 n(1~15)을 잡아, DB 이름 뒤에 `_n`을 붙인 스키마를 새로 만들어 쓰고(Flyway가 V1부터 migrate), Redis는 DB n을 쓴다(Redisson·Spring Data Redis 모두). 슬롯 15개는 같은 MySQL을 쓰는 모든 빌드와 IDE 실행이 나눠 쓰며, 빈 슬롯이 없으면 최대 10분 기다린 뒤 실패한다. 슬롯 수는 `build.gradle.kts`의 `testForkSlots`와 `SlotLocks.MAX_SLOTS`를 함께 바꾼다(`ForkSlotCountTest`)
- worktree마다 컨테이너를 띄우고 `SPRING_DATASOURCE_URL`·`SPRING_DATA_REDIS_PORT`를 바꾸는 방식도, 여러 빌드가 컨테이너 한 쌍을 함께 쓰는 방식도 된다. Redis DB 번호를 MySQL 슬롯에서 정하므로 Redis 서버를 함께 쓰는 빌드는 MySQL 서버도 함께 써야 한다. 이 변경 전 브랜치는 `FLUSHALL`로 모든 Redis DB를 지우므로 그런 브랜치와는 컨테이너를 함께 쓰지 않는다
- 테스트 컨텍스트의 Hikari는 최소 유휴 2·`idle-timeout` 10초(최대 풀 10 그대로)다. 연결 여러 개가 동시에 필요한 테스트는 시작 전에 `fillConnectionPool(n)`(BaseControllerTest)으로 풀을 채운다
- 테스트는 자기 fork 밖을 건드리지 않는다. Redis `flushall`은 쓰지 않고 인증 키 패턴 삭제를 쓴다(`RedisFlushGuardTest`). MySQL 서버 전역 상태는 `DATABASE()`로 좁혀 읽고 스키마 이름을 하드코딩하지 않는다(예외: 동률 진단 `StatementLog`의 performance_schema consumer 전환은 진단 파일에만 영향). `document()` 식별자는 `BaseDocumentTest`를 상속한 클래스 하나에서 리터럴로 쓰고, 문서 테스트는 서로 상속하지 않는다(`SnippetIdentifierOwnershipTest`)
- worktree 하나에서는 Gradle을 한 번에 하나만 돌린다(`cleanTest`·`clean`이 다른 빌드의 `build/`를 지운다). fork 구성은 클래스를 추가하거나 직전 실행이 실패하면(실패 클래스를 먼저 배정) 바뀐다. fork 구성에 따라 달라 보이는 실패는 `./gradlew test --rerun -PtestForks=1`(필요하면 `--tests`)로 다시 확인한다. `-PtestForks=1`도 슬롯 스키마·Redis DB n·위 Hikari 설정을 그대로 쓰므로 fork 배정의 영향만 걸러진다

#### 6. DB 정리 (DatabaseCleaner)
- `DatabaseCleaner`(BaseControllerTest·BaseDocumentTest는 테스트마다, BaseRepositoryTest는 `ClassLevelDatabaseCleaner`로 클래스 시작 때)는 현재 스키마(`DATABASE()`)에서 지난 정리 뒤 더러워진 테이블만 `TRUNCATE`한다. 행이 있거나, 다음 AUTO_INCREMENT가 1을 넘었거나(`information_schema_stats_expiry = 0` 세션에서 읽는다), performance_schema `table_io_waits_summary_by_table`의 `COUNT_WRITE`가 지난 정리 때와 다르거나 기록이 없으면 더러운 테이블이다. JVM에서 스키마마다 첫 정리와 AUTO_INCREMENT 열이 없는 테이블은 늘 TRUNCATE한다. 서버 상태와 서버 쓰기 기록으로 판별하므로 쓰기 경로(JPA·JdbcTemplate·픽스처 SQL·다른 컨텍스트·다른 연결)와 상관없이 각 테스트는 모든 테이블이 비고 다음 AUTO_INCREMENT가 1인 상태로 시작한다. 쓰지 않은 테이블은 TRUNCATE하지 않으므로 `INNODB_TABLES.TABLE_ID`가 그대로다. 테스트 MySQL은 performance_schema가 켜져 있고 읽을 수 있어야 한다(꺼져 있으면 매번 전체 TRUNCATE로 돌아가고 `DatabaseCleanerTest`가 실패한다). 테스트에서 세션의 `information_schema_stats_expiry`나 performance_schema 계측 설정을 바꾸지 않고, 정리는 테스트 트랜잭션 밖에서만 돈다(BaseControllerTest·BaseDocumentTest 하위 테스트에 `@Transactional`을 달지 않는다)
- `-PdbCleanerVerify=true`(검증 모드)는 정리할 때마다 새 트랜잭션에서 판별과 다른 질의로 모든 테이블을 다시 보고(`COUNT(*)`, `SHOW CREATE TABLE`의 AUTO_INCREMENT, 마지막 TRUNCATE 뒤 커밋된 쓰기를 뜻하는 `UPDATE_TIME`, performance_schema 기록 누락, 정리 중 다른 연결의 쓰기, 캐시 밖 테이블) 하나라도 어긋나면 그 테스트를 실패시킨다. 정리 방식·MySQL 버전과 설정·테이블 구조를 바꾸면 이 모드로 전체를 한 번 돌린다

#### 7. 주기 작업 (활동 아웃박스 재처리)
- 테스트 프로필은 활동 아웃박스 주기 작업을 끈다(`achievement.activity-outbox.retry-enabled: false`). 주기 작업이 필요한 테스트는 `@TestPropertySource`로 켜고 `@DirtiesContext(classMode = AFTER_CLASS)`로 그 컨텍스트를 닫는다. 캐시된 컨텍스트의 주기 작업이 같은 포크 스키마에서 다른 테스트의 `activity_outbox` 행을 처리하지 않게 하기 위해서다
- 주기 작업 배선(켬·끔, 간격)은 `ApplicationContextRunner` 테스트로 본다
- 운영은 주기 작업이 켜져 `@EnableScheduling`의 `taskScheduler`(`ThreadPoolTaskScheduler`, `TaskExecutor`이기도 하다)가 기본 후보로 더해지지만 테스트 프로필에는 없다. 그래서 운영에서는 한정자 없는 `TaskExecutor` 타입 주입이 모호하다(`TaskExecutorBackOffTest`). 실행기는 지금처럼 이름·`@Qualifier`로 주입한다

### 테스트 작성 체크리스트
- [ ] ControllerTest로 엔드포인트 검증
- [ ] DocumentTest로 API 문서 생성 (Admin 제외)
- [ ] 필요시 UseCaseTest로 비즈니스 로직 검증

---

## Exception Handling (도메인별 예외 처리 구조)

### 개요
- 각 도메인이 독립적인 예외 처리 체계를 보유
- 도메인별 예외 클래스, 에러 코드, 핸들러 분리
- 공통 기반 구조를 상속받아 일관성 유지

### 예외 처리 구조
```
common/exception/
├── DomainErrorCode.kt         # 모든 도메인 에러 코드가 구현할 인터페이스
├── BaseException.kt            # 모든 커스텀 예외의 추상 클래스
├── BaseDomainException.kt      # 도메인 예외의 추상 클래스
├── BaseExceptionHandler.kt     # 공통 예외 처리 핸들러
├── CommonErrorCode.kt          # 공통 에러 코드 (Validation 등)
└── CommonException.kt          # 공통 예외 클래스

[domain]/exception/
├── [Domain]ErrorCode.kt        # 도메인별 에러 코드 enum
├── [Domain]Exception.kt        # 도메인별 예외 클래스
└── [Domain]ExceptionHandler.kt # 도메인별 예외 핸들러
```

### 예외 처리 예시
```kotlin
enum class FeedErrorCode(
    override val code: String,
    override val status: HttpStatus,
    override val message: String
) : DomainErrorCode {
    FEED_NOT_FOUND("FD001", HttpStatus.NOT_FOUND, "피드를 찾을 수 없습니다")
}

class FeedException(
    errorCode: FeedErrorCode
) : BaseDomainException(errorCode) {
    companion object {
        fun feedNotFound() = FeedException(FeedErrorCode.FEED_NOT_FOUND)
    }
}

// 사용 예시
throw FeedException.feedNotFound()
```

### Exception Testing Rules

#### 예외 검증 시 ErrorCode Enum 사용 필수
- **테스트에서 예외 검증 시 반드시 ErrorCode enum 사용**
- **예외 메시지 문자열 직접 비교 금지**
- 단, 계약 테스트(`contract/`)는 응답 message 문자열 비교가 목적이라 이 규칙의 예외다

```kotlin
// ❌ 잘못된 예시 - 메시지 문자열 직접 비교
val exception = assertThrows<FeedException> {
    getFeedDetailUseCase.execute(query)
}
assertEquals("피드를 찾을 수 없습니다", exception.message)

// ✅ 올바른 예시 - ErrorCode enum 사용
val exception = assertThrows<FeedException> {
    getFeedDetailUseCase.execute(query)
}
assertEquals(FeedErrorCode.FEED_NOT_FOUND, exception.errorCode)
```

---

## Code Style Guidelines

### Code Comments
- **절대 주석을 작성하지 마세요**
- 코드는 자체적으로 명확해야 하며, 주석이 필요하다면 코드를 리팩토링하세요
- 예외: 복잡한 알고리즘의 수학적 설명이 필요한 경우

### Kotlin Conventions
- 함수명과 변수명은 camelCase 사용
- 클래스명은 PascalCase 사용
- 상수는 UPPER_SNAKE_CASE 사용
- 최대 라인 길이: 120자

### Documentation
- REST API는 RestDocs로 문서화
- 테스트 메서드명은 한글로 작성 가능

---

## Common Patterns

### Pagination
- Spring Data의 `Pageable`과 `Page` 사용
- 기본 페이지 크기: 20
- Sort 기본값: createdAt DESC

### Transaction Management
- UseCase 계층에서 `@Transactional` 사용
- 읽기 전용 메서드는 `@Transactional(readOnly = true)` 사용

---

## Clean Code Rules

### 메서드 복잡도 규칙

#### Indent Depth (최대 2단계)
- 한 메서드 내 중첩 깊이는 최대 2까지만 허용
- Early return 패턴 활용

```kotlin
// ❌ 잘못된 예시 - 3중첩
fun processData(data: List<Item>) {
    for (item in data) {
        if (item.isValid()) {
            if (item.needsProcessing()) {
                // 처리 로직
            }
        }
    }
}

// ✅ 올바른 예시 - 최대 2중첩
fun processData(data: List<Item>) {
    for (item in data) {
        if (!item.isValid() || !item.needsProcessing()) continue
        // 처리 로직
    }
}
```

#### Method Length (최대 15줄)
- 모든 메서드는 15줄 이내로 작성
- 복잡한 로직을 여러 작은 메서드로 분할

---

## Development Workflow

1. **새 기능 개발 시**:
   - Domain Layer 설계 (Entity, Value Object)
   - Application Layer 구현 (Port 인터페이스, UseCase)
   - Adapter Layer 구현 (Controller, Repository Adapter)
   - 테스트 작성 (ControllerTest, DocumentTest)

2. **코드 리뷰 체크리스트**:
   - [ ] 의존성 방향이 내부(Domain)를 향하는가
   - [ ] Controller가 UseCase 인터페이스만 의존하는가
   - [ ] JPA Entity와 Domain Entity가 분리되어 있는가
   - [ ] 테스트가 작성되어 있는가
   - [ ] RestDocs 문서화가 되어 있는가

---

## Member ID 사용 규칙

Member는 두 가지 식별자를 가집니다:
- `id: MemberPk` (Long) - 내부 DB PK
- `memberId: String?` - 클라이언트 대면 사용자 ID

### 규칙
- **클라이언트 응답(Response DTO)**: 반드시 `memberId`(String) 사용
- **DB FK, 내부 Command/Query**: `id`(Long PK) 값을 쓰고, 이름은 `memberPk`로 짓는다 (아래 이름 규칙)
- **`1L.toString()` 등 Long → String 변환 패턴 금지**: 클라이언트에는 실제 String `memberId` 필드를 전달

```kotlin
// ❌ 잘못된 예시 - Long PK를 클라이언트에 노출
data class SomeResponse(
    val memberId: Long  // DB PK 노출
)

// ❌ 잘못된 예시 - Long PK를 String으로 변환
val memberId = member.id.value.toString()

// ✅ 올바른 예시 - String memberId 사용
data class SomeResponse(
    val memberId: String?  // 클라이언트 대면 ID
)
val memberId = member.memberId  // String? 필드 직접 사용
```

### 테스트에서의 적용
```kotlin
// ❌ 잘못된 예시
.body("data.memberId", equalTo(member.id.toInt()))
fieldWithPath("data.memberId").type(JsonFieldType.NUMBER)

// ✅ 올바른 예시
.body("data.memberId", equalTo(member.memberId))
fieldWithPath("data.memberId").type(JsonFieldType.STRING)
```

### 이름 규칙 (`*Pk`)
- 내부 Long 회원 PK는 `memberPk`, 클라이언트 ID(String)는 `memberId`라고 부른다
  - 대상: Command·Query·Result, 입력·출력 포트, UseCase 구현, 도메인 엔티티 프로퍼티, 어댑터 메서드 파라미터, 지역 변수
  - 역할이 드러나면 `viewerPk`·`blockerPk`·`blockedPk`·`receiverPk`·`senderPk`·`authorPk`·`likerPk`처럼, 묶음은 `memberPks`·`hiddenMemberPks`처럼 쓴다
- 다음 이름은 규약이나 DB에 닿으므로 `memberId` 그대로 둔다
  - 요청·응답 DTO 프로퍼티(JSON 필드)와 어드민 템플릿이 참조하는 Result 프로퍼티
  - 컨트롤러 파라미터와 `@PathVariable`·`@RequestParam` 바인딩 이름 (P00b 엔드포인트 골든이 바인딩 이름이 없으면 Kotlin 파라미터 이름을 적는다). 파라미터 이름을 꼭 바꿔야 하면 `@PathVariable("memberId") memberPk: Long`처럼 바인딩 이름을 적는다
  - JPA 엔티티 프로퍼티, `@Column`·`@JoinColumn` 이름, Spring Data 파생 쿼리 메서드 이름과 그 파라미터, JPQL의 `:memberId`와 `@Param`
  - 로그 문구의 `memberId={}` 같은 문자열
- 포트·어댑터 메서드 이름에 든 `MemberId`(예: `findAllByMemberId`, `getHiddenMemberIds`, `getMemberIdFromToken`)는 이번 정리에서 바꾸지 않았다(파라미터·프로퍼티·지역 이름만 바꿨다). 영속 포트 메서드 이름은 어댑터가 부르는 파생 쿼리 이름과 맞춰 두고, 새로 만드는 그 밖의 메서드 이름에는 `MemberPk`를 쓴다
- `MemberPk` 값 클래스는 UseCase·포트까지만 쓴다. Spring Data 인터페이스, 컨트롤러, 직렬화 DTO 시그니처에는 쓰지 않는다

---

## Important Notes

- **Controller는 UseCase 인터페이스(Port/Input)에만 의존하세요**
- **UseCase는 Repository 인터페이스(Port/Output)에만 의존하세요**
- **JPA Entity와 Domain Entity를 분리하세요**
- **Domain 계층은 외부 의존성이 없어야 합니다**
- **Request/Response DTO는 Adapter Layer에, Command/Query/Result DTO는 Application Layer에 위치합니다**
- **@CurrentMember 어노테이션을 통한 Member 파라미터 수신은 Controller에서 허용됩니다**
- **Admin API는 Document 테스트를 작성하지 않습니다 (Controller 테스트만 작성)**
- **각 도메인은 독립적인 예외 처리 체계를 유지하세요**
