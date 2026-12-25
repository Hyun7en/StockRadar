package org.example.stockradar.feature.product.service;

import org.example.stockradar.feature.product.dto.StockChange;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StockTimelineServiceTest {

    /** 12월 23일 낮 12시. 14일의 첫날은 12월 10일이다 */
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 12, 0);

    private static StockChange change(int availability, LocalDateTime at) {
        return new StockChange(1L, availability, at);
    }

    private static LocalDateTime dec(int day, int hour) {
        return LocalDateTime.of(2026, 12, day, hour, 0);
    }

    private static List<Integer> daily(StockChange... changes) {
        return StockTimelineService.dailyStock(List.of(changes), NOW);
    }

    @Test
    void 기간_전부터_그대로면_14일이_모두_같다() {
        assertThat(daily(change(1, NOW.minusDays(100)))).hasSize(14).containsOnly(100);
        assertThat(daily(change(0, NOW.minusDays(100)))).hasSize(14).containsOnly(0);
    }

    @Test
    void 하루에_여러_번_바뀌면_재고가_있던_시간을_더한다() {
        // 22일: 6~9시, 12~15시에 재고 → 24시간 중 6시간
        List<Integer> days = daily(change(0, dec(1, 0)),
                change(1, dec(22, 6)), change(0, dec(22, 9)), change(1, dec(22, 12)), change(0, dec(22, 15)));

        assertThat(days.get(12)).isEqualTo(25);
        assertThat(days.subList(0, 12)).containsOnly(0);
        assertThat(days.get(13)).isZero();
    }

    @Test
    void 기록이_중간에_시작되면_그_전날까지는_비고_첫날은_기록된_시간만_센다() {
        // 20일 18시에 처음 수집, 21시에 품절 → 기록된 6시간 중 3시간
        List<Integer> days = daily(change(1, dec(20, 18)), change(0, dec(20, 21)));

        assertThat(days.subList(0, 10)).containsOnlyNulls();
        assertThat(days.subList(10, 14)).containsExactly(50, 0, 0, 0);
    }

    @Test
    void 자정을_넘긴_재고는_날마다_나눠_센다() {
        // 21일 18시 ~ 22일 6시
        assertThat(daily(change(0, dec(1, 0)), change(1, dec(21, 18)), change(0, dec(22, 6))).subList(10, 14))
                .containsExactly(0, 25, 25, 0);
        // 자정에 딱 바뀌면 앞날에는 들어가지 않는다
        assertThat(daily(change(0, dec(1, 0)), change(1, dec(22, 0))).subList(11, 14)).containsExactly(0, 100, 100);
        assertThat(daily(change(1, dec(22, 0))).subList(11, 14)).containsExactly(null, 100, 100);
    }

    @Test
    void 오늘은_지금까지만_센다() {
        // 오늘 9시부터 재고 → 12시간 중 3시간
        assertThat(daily(change(0, dec(1, 0)), change(1, dec(23, 9))).get(13)).isEqualTo(25);
        // 막 자정이 지났으면 지금 재고
        assertThat(StockTimelineService.dailyStock(List.of(change(1, dec(1, 0))), dec(23, 0)).get(13)).isEqualTo(100);
    }

    @Test
    void 아주_잠깐이어도_0이나_100으로_반올림하지_않는다() {
        LocalDateTime noon = dec(22, 12);
        assertThat(daily(change(0, dec(1, 0)), change(1, noon), change(0, noon.plusMinutes(1))).get(12)).isEqualTo(1);
        assertThat(daily(change(1, dec(1, 0)), change(0, noon), change(1, noon.plusMinutes(1))).get(12)).isEqualTo(99);
    }

    @Test
    void 기록이_없으면_모두_비어_있다() {
        assertThat(daily()).hasSize(14).containsOnlyNulls();
    }

    @Test
    void 재입고는_품절이었다가_들어온_마지막_시각이다() {
        assertThat(StockTimelineService.lastRestock(List.of(change(0, dec(1, 0)),
                change(1, dec(12, 3)), change(0, dec(13, 3)), change(1, dec(20, 9)), change(0, dec(21, 9))))).contains(dec(20, 9));
    }

    @Test
    void 처음_수집된_기록은_재입고가_아니다() {
        assertThat(StockTimelineService.lastRestock(List.of(change(1, dec(20, 9))))).isEmpty();
        assertThat(StockTimelineService.lastRestock(List.of(change(1, dec(20, 9)), change(0, dec(21, 9))))).isEmpty();
    }
}
