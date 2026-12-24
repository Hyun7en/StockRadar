package org.example.stockradar.feature.board.entity;

/** 신고 대상 (#265): 글이나 댓글 하나 */
public record ReportTarget(Type type, Long id) {

    public enum Type { BOARD, COMMENT }

    public static ReportTarget board(Long boardId) {
        return new ReportTarget(Type.BOARD, boardId);
    }

    public static ReportTarget comment(Long commentId) {
        return new ReportTarget(Type.COMMENT, commentId);
    }

    public boolean isBoard() {
        return type == Type.BOARD;
    }
}
