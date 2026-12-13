package com.example.mykku.admin.exception

enum class OfficialAccountProblem(val message: String) {
    NOT_CONFIGURED("공식 계정 아이디(admin.official-account.member-id)가 설정되지 않았습니다"),
    MEMBER_NOT_FOUND("설정한 공식 계정 아이디의 회원을 찾을 수 없습니다"),
    PROFILE_INCOMPLETE("공식 계정 회원의 프로필(닉네임)이 아직 완성되지 않았습니다")
}
