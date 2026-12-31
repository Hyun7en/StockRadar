package org.example.stockradar.feature.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.repository.NicknameHoldRepository;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 닉네임을 쓸 수 있는지 보고 바꾼다. 가입, 소셜 가입, 내 정보, 추천 닉네임이 모두 이 검사를 쓴다 (#362, ADR 0022) */
@Slf4j
@Service
@RequiredArgsConstructor
public class NicknameService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy년 M월 d일");

    private final MemberRepository memberRepository;
    private final NicknameHoldRepository holds;

    /**
     * 남이 쓰고 있거나, 남이 바꾼 지 30일이 안 된 닉네임인지.
     * 두 가지를 나눠 보는 순서를 지킨다: 그사이 남이 바꾸면 먼저 본 쪽(쓰는 중)이나 나중에 본 쪽(막아 둠)에서 걸린다
     *
     * @param memberCode 쓰려는 회원. 가입하는 사람이면 null
     */
    public boolean isTaken(String nickname, Long memberCode) {
        return memberRepository.existsByNickname(nickname) || holds.isHeldByOther(nickname, memberCode, LocalDateTime.now());
    }

    /** 막아 둔 닉네임도 쓰고 있는 닉네임과 똑같이 거절한다. 누가 방금 바꿨는지 알려 주지 않는다 */
    public void requireFree(String nickname, Long memberCode) {
        if (isTaken(nickname, memberCode)) {
            throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME);
        }
    }

    /** 회원이 이 닉네임으로 바꿀 수 있는지. 그대로 두는 것은 늘 된다 */
    public void requireChangeable(Member member, String nickname) {
        if (nickname.equals(member.getNickname())) {
            return;
        }
        LocalDateTime changeableAt = member.nicknameChangeableAt(LocalDateTime.now());
        if (changeableAt != null) {
            throw new BusinessException(ErrorCode.NICKNAME_CHANGED_RECENTLY,
                    "닉네임은 30일에 한 번 바꿀 수 있습니다. " + changeableAt.format(DAY) + "부터 다시 바꿀 수 있습니다.");
        }
        // 대소문자만 바꾸면 같은 닉네임이라 중복이 아니다
        if (!nickname.equalsIgnoreCase(member.getNickname())) {
            requireFree(nickname, member.getMemberCode());
        }
    }

    /** 바꾸고 예전 닉네임을 막아 둔다. 동시에 두 번 바꾸지 못하게 부르는 쪽이 회원 행을 잠근 채로 부른다 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void change(Member member, String nickname) {
        requireChangeable(member, nickname);
        String before = member.getNickname();
        if (nickname.equals(before)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        if (!nickname.equalsIgnoreCase(before)) { // 같은 닉네임이면 막아 둘 것이 없다
            holds.hold(before, member.getMemberCode(), now.plusDays(Member.NICKNAME_CHANGE_DAYS));
        }
        member.changeNickname(nickname, now);
    }

    /** 기한이 지난 것을 매일 지운다. 검사는 기한을 보므로 지우기 전에도 다른 사람이 쓸 수 있다 */
    @Scheduled(cron = "0 40 2 * * *")
    @Transactional
    public void deleteExpiredHolds() {
        log.info("30일 지난 예전 닉네임 삭제: {}건", holds.deleteExpired(LocalDateTime.now()));
    }
}
