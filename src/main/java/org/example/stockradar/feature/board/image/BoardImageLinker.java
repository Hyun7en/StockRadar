package org.example.stockradar.feature.board.image;

import lombok.RequiredArgsConstructor;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.BoardImage;
import org.example.stockradar.feature.board.repository.BoardImageRepository;
import org.example.stockradar.feature.board.repository.BoardRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 글을 쓰거나 고칠 때 사진을 붙이고 뗀다 (#275). 글을 저장하는 트랜잭션 안에서 부른다 */
@Component
@RequiredArgsConstructor
public class BoardImageLinker {

    private final BoardRepository boardRepository;
    private final BoardImageRepository imageRepository;

    /** 비회원 글에는 사진을 붙일 수 없다 */
    public void rejectForGuest(List<UUID> imageIds) {
        if (!CollectionUtils.isEmpty(imageIds)) {
            throw new BusinessException(ErrorCode.IMAGE_NOT_ATTACHABLE, "비회원 글에는 사진을 붙일 수 없습니다.");
        }
    }

    /**
     * 회원 글의 사진을 이 목록과 순서로 맞춘다. 빠진 사진은 뗀다.
     * 목록이 null이면 사진을 다루지 않는 화면이 보낸 것이라 그대로 둔다.
     * 고칠 때는 READ COMMITTED여야 한다. 아니면 글을 잠그기 전에 본 옛 사진 목록을 다시 읽는다
     */
    public void link(Board board, List<UUID> imageIds) {
        if (imageIds == null) {
            return;
        }
        // 같은 글을 동시에 고쳐도 차례로 처리돼 4장을 넘지 않는다
        boardRepository.lockRow(board.getBoardId());
        Set<UUID> ids = new HashSet<>(imageIds);
        imageRepository.findByBoardId(board.getBoardId()).forEach(image -> ids.add(image.imageId()));
        if (ids.isEmpty()) {
            return;
        }
        Map<UUID, BoardImage> images = imageRepository.lockAll(ids).stream()
                .collect(Collectors.toMap(BoardImage::getImageId, Function.identity()));

        for (int i = 0; i < imageIds.size(); i++) {
            BoardImage image = images.remove(imageIds.get(i));
            if (image == null || !image.canAttachTo(board)) {
                throw new BusinessException(ErrorCode.IMAGE_NOT_ATTACHABLE);
            }
            image.attach(board, i);
        }
        images.values().forEach(BoardImage::detach); // 목록에 없는 것은 이 글에 붙어 있던 사진뿐이다
    }
}
