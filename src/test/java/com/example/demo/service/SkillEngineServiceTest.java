package com.example.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.demo.entity.MonsterMaster;
import com.example.demo.entity.SkillMaster;
import com.example.demo.model.BattleContext;
import com.example.demo.model.BattleMonster;
import com.example.demo.model.BattleSkill;

class SkillEngineServiceTest {

    private SkillEngineService engine;
    private BattleContext context;

    @BeforeEach
    void setUp() {
        MessageService messageService = new MessageService();
        StaticMessageSource source = new StaticMessageSource();
        source.setUseCodeAsDefaultMessage(true);
        ReflectionTestUtils.setField(messageService, "messageSource", source);
        engine = new SkillEngineService();
        ReflectionTestUtils.setField(engine, "messageService", messageService);
        context = new BattleContext();
    }

    private static SkillMaster skill(int id, String type, int value, int multiplier, String target) {
        SkillMaster s = new SkillMaster();
        s.setId(id);
        s.setName("技" + id);
        s.setEffectType(type);
        s.setDamageValue(value);
        s.setDamageMultiplier(multiplier);
        s.setChangeAtk(100);
        s.setChangeSpeed(100);
        s.setTargetType(target);
        s.setMaxUses(5);
        return s;
    }

    private BattleMonster monster(int hp, int armor, int attack, boolean player, SkillMaster... skills) {
        MonsterMaster m = new MonsterMaster();
        m.setId(1);
        m.setName(player ? "味方" : "敵");
        m.setHp(hp);
        m.setArmor(armor);
        m.setAttack(attack);
        m.setSpeed(5);
        List<BattleSkill> list = new ArrayList<>();
        for (SkillMaster s : skills) list.add(new BattleSkill(s));
        BattleMonster b = new BattleMonster(m, list, player);
        (player ? context.getPlayerParty() : context.getEnemyParty()).addParty(b);
        return b;
    }

    @Test
    void 通常攻撃は攻撃力そのままのダメージ() {
        SkillMaster attack = skill(901, "BASIC_ATTACK", 0, 1, "ENEMY");
        BattleMonster hero = monster(100, 0, 30, true, attack);
        BattleMonster enemy = monster(100, 0, 1, false);
        engine.executeSkill(hero, enemy, 901, context);
        assertEquals(70, enemy.getCurrentHp());
    }

    @Test
    void 攻撃技は攻撃力と技ダメージの合計() {
        SkillMaster tackle = skill(7, "ATK", 15, 0, "ENEMY");
        BattleMonster hero = monster(100, 0, 10, true, tackle);
        BattleMonster enemy = monster(100, 0, 1, false);
        engine.executeSkill(hero, enemy, 7, context);
        assertEquals(75, enemy.getCurrentHp());
        assertEquals(4, hero.getSkills().get(0).getRemainingUses());
    }

    @Test
    void みね打ちで倒すとHPがぴったり0になる() {
        SkillMaster mine = skill(SkillEngineService.SKILL_ID_MINE_UCHI, "ATK", 1, 1, "ENEMY");
        BattleMonster hero = monster(100, 0, 999, true, mine);
        BattleMonster enemy = monster(10, 5, 1, false);
        engine.executeSkill(hero, enemy, SkillEngineService.SKILL_ID_MINE_UCHI, context);
        assertTrue(enemy.isTameable());
    }

    @Test
    void 自爆は自分のHPとアーマーから威力を決め全体に当てて自分は倒れる() {
        SkillMaster bomb = skill(9, "SUICIDE_ATTACK", 0, 3, "ENEMY_ALL");
        BattleMonster enemy = monster(10, 5, 1, false, bomb);
        BattleMonster a = monster(100, 0, 1, true);
        BattleMonster b = monster(100, 0, 1, true);
        engine.executeSkill(enemy, a, 9, context);
        assertEquals(55, a.getCurrentHp());
        assertEquals(55, b.getCurrentHp());
        assertFalse(enemy.isAlive());
        assertFalse(enemy.isTameable());
    }

    @Test
    void アーマー追加は最大値を超えられる() {
        SkillMaster harden = skill(8, "ARMOR_ADD", 0, 0, "SELF");
        harden.setChangeArmor(15);
        BattleMonster m = monster(10, 5, 1, false, harden);
        engine.executeSkill(m, null, 8, context);
        assertEquals(20, m.getCurrentArmor());
    }

    @Test
    void 使用回数が切れた技は使えない() {
        SkillMaster once = skill(30, "ARMOR_ADD", 0, 0, "SELF");
        once.setMaxUses(1);
        once.setChangeArmor(100);
        BattleMonster m = monster(10, 0, 1, false, once);
        engine.executeSkill(m, null, 30, context);
        engine.executeSkill(m, null, 30, context);
        assertEquals(100, m.getCurrentArmor());
    }

    @Test
    void 秘薬で技の使用回数が回復する() {
        SkillMaster tackle = skill(7, "ATK", 15, 0, "ENEMY");
        SkillMaster potion = skill(915, "HEAL_USE", 0, 0, "SELF");
        BattleMonster hero = monster(100, 0, 10, true, tackle, potion);
        monster(1000, 0, 1, false);
        hero.getSkills().get(0).setRemainingUses(0);
        engine.executeSkill(hero, null, 915, context);
        assertEquals(5, hero.getSkills().get(0).getRemainingUses());
    }
}
