package org.example.stockradar.global.exception;

import lombok.Getter;
import lombok.AllArgsConstructor;

// ErrorCode.java
@Getter
@AllArgsConstructor
public enum ErrorCode {
    // 400 Bad Request
    INVALID_INPUT(400, "ERR-001", "잘못된 입력", "입력 값이 유효하지 않습니다."),
    PASSWORD_MISMATCH(400, "ERR-017", "비밀번호 불일치", "비밀번호가 일치하지 않습니다."),
    PHONE_NOT_VERIFIED(400, "ERR-025", "휴대폰 미인증", "휴대폰 인증이 완료되지 않았습니다."),
    VERIFY_CODE_MISMATCH(400, "ERR-026", "인증번호 불일치", "인증번호가 일치하지 않거나 만료되었습니다."),
    EMAIL_NOT_VERIFIED(400, "ERR-031", "이메일 미인증", "이메일 인증이 완료되지 않았습니다."),
    INVALID_RESET_TOKEN(400, "ERR-030", "재설정 링크 만료", "유효하지 않거나 만료된 링크입니다. 비밀번호 재설정을 다시 요청해주세요."),
    SOCIAL_SIGNUP_EXPIRED(400, "ERR-051", "가입 대기 만료", "가입을 마칠 수 있는 시간(10분)이 지났습니다. 다시 로그인해 주세요."),
    GUEST_LINK_NOT_ALLOWED(400, "ERR-036", "링크 금지", "비회원은 글과 댓글에 링크를 넣을 수 없습니다. 로그인하면 넣을 수 있습니다."),
    INVALID_IMAGE(400, "ERR-046", "읽을 수 없는 사진", "사진을 읽지 못했습니다. JPEG 파일인지 확인해 주세요."),
    IMAGE_NOT_ATTACHABLE(400, "ERR-047", "붙일 수 없는 사진", "붙일 수 없는 사진이 있습니다. 사진을 빼고 다시 올려 주세요."),
    REPLY_NOT_ALLOWED(400, "ERR-040", "답글 불가", "이 댓글에는 답글을 쓸 수 없습니다."),

    // 401 Unauthorized
    UNAUTHORIZED(401, "ERR-002", "인증 실패", "인증 정보가 없거나 유효하지 않습니다."),
    LOGIN_FAILED(401, "ERR-027", "로그인 실패", "아이디 또는 비밀번호가 올바르지 않습니다."),

    // 403 Forbidden
    FORBIDDEN(403, "ERR-003", "접근 거부", "해당 리소스에 대한 접근 권한이 없습니다."),
    NOT_AUTHOR(403, "ERR-018", "작성자 아님", "작성자만 수정/삭제할 수 있습니다."),
    OWN_BOARD_LIKE(403, "ERR-039", "자기 글 추천", "자기 글은 추천할 수 없습니다."),
    OWN_REPORT(403, "ERR-041", "자기 글 신고", "자기 글과 댓글은 신고할 수 없습니다."),

    // 404 Not Found
    RESOURCE_NOT_FOUND(404, "ERR-004", "리소스 없음", "요청하신 리소스를 찾을 수 없습니다."),
    MEMBER_NOT_FOUND(404, "ERR-007", "회원 없음", "해당 회원을 찾을 수 없습니다."),
    INQUIRY_NOT_FOUND(404, "ERR-014", "문의 없음", "취소했거나 없는 문의입니다."),
    BOARD_NOT_FOUND(404, "ERR-019", "게시글 없음", "게시글을 찾을 수 없습니다."),
    COMMENT_NOT_FOUND(404, "ERR-020", "댓글 없음", "댓글을 찾을 수 없습니다."),
    INTEREST_PRODUCT_NOT_FOUND(404, "ERR-021", "관심 상품 없음", "관심 상품을 찾을 수 없습니다."),
    IMAGE_NOT_FOUND(404, "ERR-048", "사진 없음", "사진을 찾을 수 없습니다."),
    NEWS_NOT_FOUND(404, "ERR-044", "뉴스 없음", "이미 지운 뉴스입니다."),
    PRODUCT_NOT_FOUND(404, "ERR-205", "상품 없음", "상품을 조회 할수 없습니다."),

    // 405 Method Not Allowed
    METHOD_NOT_ALLOWED(405, "ERR-037", "지원하지 않는 요청", "이 주소에서 지원하지 않는 요청 방식입니다."),

    // 413 Content Too Large
    IMAGE_TOO_LARGE(413, "ERR-049", "큰 파일", "사진은 3MB까지 올릴 수 있습니다."),

    // 415 Unsupported Media Type
    UNSUPPORTED_MEDIA_TYPE(415, "ERR-038", "지원하지 않는 형식", "요청 본문은 JSON으로 보내 주세요."),

    // 409 Conflict
    DUPLICATE_MEMBER(409, "ERR-022", "중복 회원", "이미 존재하는 이메일입니다."),
    DUPLICATE_NICKNAME(409, "ERR-034", "중복 닉네임", "이미 쓰고 있는 닉네임입니다. 다른 닉네임을 써 주세요."),
    DUPLICATE_INTEREST_PRODUCT(409, "ERR-023", "중복 관심 상품", "이미 관심 상품으로 등록되어 있습니다."),
    INQUIRY_ALREADY_ANSWERED(409, "ERR-029", "답변 완료 문의", "이미 답변한 문의입니다."),
    INQUIRY_CHANGED(409, "ERR-053", "고친 문의", "답변을 쓰는 사이 문의한 사람이 문의를 고쳤습니다. 고친 문의를 보고 답변해 주세요."),
    INQUIRY_MAIL_NOT_FAILED(409, "ERR-052", "다시 보낼 수 없는 메일", "보내지 못한 답변 메일만 다시 보낼 수 있습니다."),
    ALREADY_REPORTED(409, "ERR-042", "중복 신고", "이미 신고했습니다."),
    REPORT_ALREADY_RESOLVED(409, "ERR-043", "처리한 신고", "이미 처리한 신고입니다."),
    NICKNAME_CHANGED_RECENTLY(409, "ERR-055", "닉네임 변경 제한", "닉네임은 30일에 한 번 바꿀 수 있습니다."),
    PASSWORD_NOT_SET(409, "ERR-056", "비밀번호 없음", "비밀번호가 없는 계정입니다. 비밀번호를 먼저 만들어 주세요."),
    PASSWORD_ALREADY_SET(409, "ERR-057", "이미 있는 비밀번호", "이미 비밀번호가 있는 계정입니다. 비밀번호 변경을 이용해 주세요."),
    EMAIL_NOT_SET(409, "ERR-058", "이메일 없음", "이메일이 없는 계정은 쓸 수 없습니다."),
    IDENTITY_NOT_CONFIRMED(403, "ERR-059", "본인 확인 필요", "본인 확인을 먼저 해 주세요. 확인한 뒤 10분이 지났으면 다시 확인해 주세요."),
    REJOIN_BLOCKED(409, "ERR-060", "다시 가입 제한", "탈퇴한 지 30일이 지나야 다시 가입할 수 있습니다."),
    NOT_RESTORABLE(409, "ERR-054", "되살릴 수 없음", "이미 되살렸거나 쓴 사람이 지운 것입니다."),
    DUPLICATE_NEWS(409, "ERR-045", "중복 뉴스", "이미 올린 기사 주소입니다."),
    LAST_LOGIN_METHOD(409, "ERR-032", "마지막 로그인 방법", "로그인할 수 있는 방법이 이 소셜 계정뿐이라 해제할 수 없습니다. 비밀번호를 먼저 만들어 주세요."),

    // 429 Too Many Requests
    TOO_MANY_REQUESTS(429, "ERR-028", "요청 과다", "요청이 너무 많습니다. 잠시 후 다시 시도해주세요."),

    // 500 Internal Server Error
    INTERNAL_SERVER_ERROR(500, "ERR-005", "서버 오류", "관리자에게 문의하세요."),

    // 502 Bad Gateway
    NOTIFICATION_SEND_FAILED(502, "ERR-024", "알림 발송 실패", "메일·SMS·Discord로 알림을 보내지 못했습니다."),

    // 503 Service Unavailable
    SERVICE_UNAVAILABLE(503, "ERR-033", "일시적 장애", "서버가 잠시 응답하지 못합니다. 잠시 후 다시 시도해주세요."),

    // 507 Insufficient Storage
    IMAGE_STORAGE_FULL(507, "ERR-050", "사진 저장 공간 부족", "사진을 저장할 공간이 가득 차서 지금은 올릴 수 없습니다.");


    private final int httpStatus;          // HTTP 상태 코드
    private final String errorCode;        // 고유 에러 코드
    private final String errorMessage;     // 에러 메시지
    private final String description;      // 상세 설명
}
