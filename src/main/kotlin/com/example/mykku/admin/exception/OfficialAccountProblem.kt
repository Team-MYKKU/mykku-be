package com.example.mykku.admin.exception

enum class OfficialAccountProblem(val message: String) {
    NOT_CONFIGURED("공식 계정 회원 PK와 아이디(admin.official-account.member-pk, member-id)를 모두 설정해야 합니다"),
    MEMBER_NOT_FOUND("설정한 공식 계정 회원 PK의 회원을 찾을 수 없습니다(탈퇴했을 수 있습니다)"),
    MEMBER_ID_MISMATCH("공식 계정 회원의 지금 아이디가 설정한 아이디와 다릅니다(아이디를 바꿨거나 다른 회원일 수 있습니다)"),
    PROFILE_INCOMPLETE("공식 계정 회원의 프로필(닉네임)이 아직 완성되지 않았습니다")
}
