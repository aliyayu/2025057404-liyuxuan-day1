package com.example.scheduler.solve;

import com.example.scheduler.schedule.Assignment;
import com.example.scheduler.schedule.Conflict;
import com.example.scheduler.schedule.ScheduleValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Day3 任务2 第一步：独立对照测试。
 *
 * <p>不使用 Spring、不连接数据库，也不复用 ScheduleSolver 的任何剪枝/搜索逻辑：
 * 直接对 A、B、C、D 四班的位置做四重循环（3×1×2×2 = 12 份完整课表），
 * 每份完整课表交给第 2 天 ScheduleValidator.checkAll，仅汇总通过硬约束的组合并按总罚分升序输出。
 */
class ExhaustiveCheckTest {

    @Test
    @DisplayName("穷举 12 份完整课表：恰好 2 份可行，总罚分升序为 4（A=P3,C=P2,D=P2）与 7（A=P2,C=P3,D=P3）")
    void enumerateAllCombinationsIndependently() {
        SolveInput input = Day03Fixtures.original();
        List<Placement> a = input.placementsOf("A");
        List<Placement> b = input.placementsOf("B");
        List<Placement> c = input.placementsOf("C");
        List<Placement> d = input.placementsOf("D");
        assertThat(a).hasSize(3);
        assertThat(b).hasSize(1);
        assertThat(c).hasSize(2);
        assertThat(d).hasSize(2);

        int checked = 0;
        List<ValidSchedule> valid = new ArrayList<>();
        for (Placement pa : a) {
            for (Placement pb : b) {
                for (Placement pc : c) {
                    for (Placement pd : d) {
                        checked++;
                        List<Assignment> assignments = List.of(pa.assignment(), pb.assignment(),
                                pc.assignment(), pd.assignment());
                        List<Conflict> conflicts = ScheduleValidator.checkAll(input.context(), assignments);
                        if (conflicts.isEmpty()) {
                            int total = pa.penalty() + pb.penalty() + pc.penalty() + pd.penalty();
                            Map<String, String> detail = new LinkedHashMap<>();
                            detail.put("A", pa.slotCode() + "/" + pa.roomCode() + "(罚分" + pa.penalty() + ")");
                            detail.put("B", pb.slotCode() + "/" + pb.roomCode() + "(罚分" + pb.penalty() + ")");
                            detail.put("C", pc.slotCode() + "/" + pc.roomCode() + "(罚分" + pc.penalty() + ")");
                            detail.put("D", pd.slotCode() + "/" + pd.roomCode() + "(罚分" + pd.penalty() + ")");
                            valid.add(new ValidSchedule(total, detail));
                        }
                    }
                }
            }
        }
        valid.sort(Comparator.comparingInt(ValidSchedule::totalPenalty));

        System.out.println("[D3-01][exhaustive] checked=" + checked + " feasible=" + valid.size());
        for (ValidSchedule schedule : valid) {
            System.out.println("[D3-01][exhaustive] totalPenalty=" + schedule.totalPenalty() + " detail=" + schedule.detail());
        }

        assertThat(checked).isEqualTo(12);
        assertThat(valid).hasSize(2);
        assertThat(valid).extracting(ValidSchedule::totalPenalty).containsExactly(4, 7);

        Map<String, String> best = valid.get(0).detail();
        assertThat(best).containsEntry("A", "MON-P3/E101(罚分4)")
                .containsEntry("B", "MON-P1/E201(罚分0)")
                .containsEntry("C", "MON-P2/E201(罚分0)")
                .containsEntry("D", "MON-P2/E101(罚分0)");

        Map<String, String> second = valid.get(1).detail();
        assertThat(second).containsEntry("A", "MON-P2/E101(罚分1)")
                .containsEntry("B", "MON-P1/E201(罚分0)")
                .containsEntry("C", "MON-P3/E201(罚分5)")
                .containsEntry("D", "MON-P3/E101(罚分1)");
    }

    private record ValidSchedule(int totalPenalty, Map<String, String> detail) {
    }
}