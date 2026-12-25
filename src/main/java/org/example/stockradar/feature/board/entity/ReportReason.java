package org.example.stockradar.feature.board.entity;

/** 신고 이유 (#265). 화면 이름은 frontend/src/api/reports.ts */
public enum ReportReason {
    /** 광고·도배 */ SPAM,
    /** 욕설·비방 */ ABUSE,
    /** 개인정보 노출 */ PRIVACY,
    /** 저작권 침해 */ COPYRIGHT,
    /** 불법 정보 */ ILLEGAL,
    /** 기타 */ OTHER
}
