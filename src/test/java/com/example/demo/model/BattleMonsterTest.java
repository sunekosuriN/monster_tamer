package com.example.demo.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;

import org.junit.jupiter.api.Test;

import com.example.demo.entity.MonsterMaster;

class BattleMonsterTest {

    static BattleMonster monster(int hp, int armor, int attack, int speed, boolean player) {
        MonsterMaster m = new MonsterMaster();
        m.setId(1);
        m.setName("テスト");
        m.setHp(hp);
        m.setArmor(armor);
        m.setAttack(attack);
        m.setSpeed(speed);
        return new BattleMonster(m, new ArrayList<>(), player);
    }

    @Test
    void アーマーから先に減り残りがHPに通る() {
        // 仕様書の例: アーマー10、HP10 に 15 ダメージ → アーマー0、HP5
        BattleMonster m = monster(10, 10, 1, 1, false);
        m.applyDamage(15);
        assertEquals(0, m.getCurrentArmor());
        assertEquals(5, m.getCurrentHp());
    }

    @Test
    void 防御中はダメージが半分になる() {
        BattleMonster m = monster(100, 0, 1, 1, true);
        m.setGuarding(true);
        m.applyDamage(40);
        assertEquals(80, m.getCurrentHp());
    }

    @Test
    void HPがぴったり0なら仲間にできる_マイナスならできない() {
        BattleMonster exact = monster(10, 0, 1, 1, false);
        exact.applyDamage(10);
        assertTrue(exact.isTameable());

        BattleMonster over = monster(10, 0, 1, 1, false);
        over.applyDamage(11);
        assertFalse(over.isAlive());
        assertFalse(over.isTameable());
    }

    @Test
    void みね打ちはHPを0で止める() {
        BattleMonster m = monster(10, 0, 1, 1, false);
        m.applyDamage(999, 1, true);
        assertEquals(0, m.getCurrentHp());
        assertTrue(m.isTameable());
    }

    @Test
    void 鎧砕きはアーマーを2倍の効率で削る() {
        BattleMonster m = monster(100, 20, 1, 1, false);
        m.applyDamage(15, 2, false);
        // アーマー20は10ダメージで削り切り、残り5がHPへ
        assertEquals(0, m.getCurrentArmor());
        assertEquals(95, m.getCurrentHp());
    }

    @Test
    void ステータス変化は3ターン後に元に戻る() {
        BattleMonster m = monster(10, 0, 100, 10, true);
        m.applyStatus(150, 100);
        assertEquals(150, m.getCurrentAttack());
        assertFalse(m.tickStatusChanges());
        assertFalse(m.tickStatusChanges());
        assertTrue(m.tickStatusChanges());
        assertEquals(100, m.getCurrentAttack());
    }

    @Test
    void 戦闘後はアーマーとステータスが戻りHPは持ち越す() {
        BattleMonster m = monster(100, 50, 10, 10, true);
        m.applyDamage(70);
        m.applyStatus(200, 50);
        m.cleanupAfterBattle();
        assertEquals(50, m.getCurrentArmor());
        assertEquals(80, m.getCurrentHp());
        assertEquals(10, m.getCurrentAttack());
        assertEquals(10, m.getCurrentSpeed());
    }

    @Test
    void 能力の変化は重ねがけしても元の半分から3倍の範囲に収まる() {
        BattleMonster m = new BattleMonster();
        m.setBaseAttack(100);
        m.setCurrentAttack(100);
        m.setBaseSpeed(10);
        m.setCurrentSpeed(10);
        for (int i = 0; i < 5; i++) {
            m.applyStatus(10, 200);
        }
        assertEquals(50, m.getCurrentAttack());
        assertEquals(30, m.getCurrentSpeed());
    }
}
