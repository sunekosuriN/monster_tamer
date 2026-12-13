package com.example.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.example.demo.controller.SkillSelectController;
import com.example.demo.model.BattleContext;
import com.example.demo.model.BattleMonster;
import com.example.demo.model.GameState;
import com.example.demo.model.PlayerCommand;
import com.example.demo.service.BattleService;
import com.example.demo.service.DungeonService;
import com.example.demo.service.HeroService;

/**
 * 今回追加した遊びの仕組み（通常の勇者、強化ポイント、2層ごとの敵、防御の先行、卵イベント）のテスト
 */
@SpringBootTest(properties = "game.event.egg-chance=100")
class GameFeatureTest {

    @Autowired
    private BattleService battleService;
    @Autowired
    private DungeonService dungeonService;
    @Autowired
    private HeroService heroService;
    @Autowired
    private GameState gameState;
    @Autowired
    private SkillSelectController skillSelect;

    @BeforeEach
    void newSession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(new MockHttpSession());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertTrue(skillSelect.initPlayer(List.of(911, 912, 914)));
    }

    @AfterEach
    void clearSession() {
        RequestContextHolder.resetRequestAttributes();
    }

    private BattleMonster hero() {
        return gameState.getPlayerParty().getParty().get(0);
    }

    @Test
    void 通常の勇者は無敵ではない能力で始まる() {
        BattleMonster hero = hero();
        assertEquals("勇者", hero.getName());
        assertEquals(200, hero.getMaxHp());
        assertEquals(20, hero.getBaseAttack());
        assertEquals(5, hero.getSkills().size()); // 通常攻撃・防御 + 選んだ3つ
    }

    @Test
    void 敵は2層ごとに強くなりボス層は9層の編成を使う() {
        assertEquals(1, dungeonService.enemyDataFloor(1));
        assertEquals(1, dungeonService.enemyDataFloor(2));
        assertEquals(2, dungeonService.enemyDataFloor(3));
        assertEquals(3, dungeonService.enemyDataFloor(6));
        assertEquals(4, dungeonService.enemyDataFloor(8));
        assertEquals(9, dungeonService.enemyDataFloor(9));
        assertEquals("ドラゴンの間", dungeonService.areaName(7));
        assertEquals("祭壇", dungeonService.areaName(9));
    }

    @Test
    void 防御は素早さに関係なく最初に行う() {
        BattleContext ctx = battleService.startBattle();
        hero().setCurrentSpeed(0);
        ctx.getEnemyParty().getParty().forEach(e -> e.setCurrentSpeed(999));

        BattleContext after = battleService.processTurn(List.of(command(0, 902, null)));
        assertTrue(after.getLogs().get(0).startsWith("勇者の 防御"), "最初のログ: " + after.getLogs().get(0));
    }

    @Test
    void 層をクリアすると強化ポイントがもらえ主人公を強化できる() {
        BattleContext ctx = battleService.startBattle();
        ctx.getEnemyParty().getParty().forEach(e -> e.setCurrentHp(-1));
        battleService.processTurn(List.of(command(0, 902, null)));
        assertTrue(ctx.isBattleOver() && ctx.isVictory());

        assertEquals("/floor_clear", battleService.finishBattle());
        assertEquals(heroService.getPointsPerFloor(), gameState.getUpgradePoints());
        assertEquals("/battle", gameState.getNextPage());
        assertEquals(2, gameState.getCurrentFloor());

        int maxHp = hero().getMaxHp();
        assertTrue(heroService.upgrade(gameState, HeroService.Stat.HP));
        assertEquals(maxHp + 5, hero().getMaxHp());
        assertEquals(heroService.getPointsPerFloor() - 1, gameState.getUpgradePoints());
    }

    @Test
    void ボス層の手前で卵を壊すと黒龍が襲い掛かってくる() {
        gameState.setCurrentFloor(GameState.MAX_FLOOR - 1);
        BattleContext ctx = battleService.startBattle();
        assertTrue(ctx.isEggEvent());
        BattleMonster egg = ctx.getEnemyParty().getParty().get(0);
        assertEquals(BattleService.EGG_MONSTER_ID, egg.getId());

        // 卵を壊す（HPをマイナスにする）
        hero().setCurrentAttack(9999);
        BattleContext after = battleService.processTurn(List.of(command(0, 901, 0)));
        assertFalse(after.isBattleOver(), "黒龍が出て戦闘が続くはず");
        assertEquals(BattleService.BLACK_DRAGON_MONSTER_ID, after.getEnemyParty().getParty().get(0).getId());
    }

    @Test
    void 層をクリアすると仲間が成長する() {
        BattleMonster ally = new BattleMonster();
        ally.setName("テスト仲間");
        ally.setMaxHp(100);
        ally.setCurrentHp(50);
        ally.setBaseAttack(10);
        ally.setCurrentAttack(10);
        gameState.addMonsterIfPossible(ally);

        heroService.growAllies(gameState);
        assertEquals(110, ally.getMaxHp());
        assertEquals(60, ally.getCurrentHp());
        assertEquals(11, ally.getBaseAttack());
        assertEquals(200, hero().getMaxHp(), "主人公はポイントで強化するので成長しない");
    }

    private static PlayerCommand command(int actor, int skillId, Integer target) {
        PlayerCommand c = new PlayerCommand();
        c.setActorIndex(actor);
        c.setSkillId(skillId);
        c.setTargetIndex(target);
        return c;
    }
}
