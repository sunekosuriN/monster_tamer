package com.example.demo.balance;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.example.demo.controller.SkillSelectController;
import com.example.demo.model.GameState;
import com.example.demo.service.BattleService;
import com.example.demo.service.HeroService;

/**
 * 難易度の確認用シミュレーション（自動プレイを何百回も行い、クリア率や負けた層を表示する）。普段のテストでは動かさない。
 * 負けた時の様子を見る: -DlossInfo=true、ある層の戦闘ログを target/sim_trace.txt に書く: -DtraceFloor=9
 *   ./mvnw test -Dtest=BalanceSimulationTest -Dbalance=true
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "balance", matches = "true")
class BalanceSimulationTest {

    @Autowired
    private BattleService battle;
    @Autowired
    private HeroService hero;
    @Autowired
    private GameState state;
    @Autowired
    private SkillSelectController skillSelect;

    @Test
    void simulate() {
        int games = Integer.getInteger("games", 300);
        String skills = System.getProperty("skills", "911,912,914");
        boolean tame = !"false".equals(System.getProperty("tame"));
        List<Integer> skillIds = new ArrayList<>();
        for (String s : skills.split(",")) skillIds.add(Integer.parseInt(s.trim()));

        int clears = 0;
        Map<Integer, Integer> deaths = new TreeMap<>();
        Map<String, Integer> causes = new TreeMap<>();
        Map<Integer, Long> turnSum = new TreeMap<>();
        Map<Integer, Integer> turnCnt = new TreeMap<>();
        long tames = 0;
        Map<String, Integer> clearParties = new TreeMap<>();

        for (int g = 0; g < games; g++) {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.setSession(new MockHttpSession());
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
            skillSelect.initPlayer(skillIds);
            AutoPlayer.Result r = new AutoPlayer(battle, hero, state, tame).play();
            tames += r.tames;
            r.turnsByFloor.forEach((f, t) -> {
                turnSum.merge(f, (long) t, Long::sum);
                turnCnt.merge(f, 1, Integer::sum);
            });
            if ("/game_clear".equals(r.end)) {
                clears++;
                clearParties.merge(String.join(",", r.party), 1, Integer::sum);
            } else {
                deaths.merge(r.lastFloor, 1, Integer::sum);
                causes.merge(r.lastFloor + ":" + r.deathCause, 1, Integer::sum);
            }
            RequestContextHolder.resetRequestAttributes();
        }

        System.out.println("===== BALANCE skills=" + skills + " tame=" + tame + " =====");
        System.out.printf("clear %d / %d (%.1f%%), tames/game %.2f%n", clears, games, clears * 100.0 / games, tames * 1.0 / games);
        System.out.println("game over by floor: " + deaths);
        turnSum.forEach((f, s) -> System.out.printf("floor %d avg turns %.1f (n=%d)%n", f, s * 1.0 / turnCnt.get(f), turnCnt.get(f)));
        causes.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12)
                .forEach(e -> System.out.println("  lost " + e.getValue() + "x at " + e.getKey()));
        clearParties.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5)
                .forEach(e -> System.out.println("  cleared " + e.getValue() + "x with " + e.getKey()));
    }
}
