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
