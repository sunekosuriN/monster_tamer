package com.example.demo.service;

import java.util.Comparator;
import java.util.List;
import java.util.Random;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.example.demo.entity.EnemyActionPattern;
import com.example.demo.entity.MonsterMaster;
import com.example.demo.model.BattleContext;
import com.example.demo.model.BattleMonster;
import com.example.demo.model.BattleSkill;
import com.example.demo.repository.EnemyActionPatternRepository;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 敵モンスターの行動決定（ルールベースAI）
 * 優先度の高い順に「条件」と「発動率」をチェックし、通ったパターンの技を使う。
 * 全部外れたら通常攻撃。
 */
@Service
public class EnemyAIService {

    @Autowired
    private EnemyActionPatternRepository patternRepository;

    private final Random random = new Random();

    /**
     * 行動パターンで使われる技IDの一覧（モンスターの技1〜3以外の技を使うパターンがあるため、敵生成時に持たせる）
     */
    public List<Integer> getPatternSkillIds(int monsterId) {
        return patternRepository.findByMonsterIdOrderByPriorityDesc(monsterId).stream()
                .map(EnemyActionPattern::getActionSkillId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
    }

    /**
     * 敵の行動を決定する
     */
    public AIResult decideAction(BattleMonster enemy, BattleContext context) {
        List<EnemyActionPattern> patterns = patternRepository.findByMonsterIdOrderByPriorityDesc(enemy.getId());

        EnemyActionPattern selectedPattern = null;
        for (EnemyActionPattern pattern : patterns) {
            // 持っていない技・使用回数が切れた技は選ばない
            if (!canUseSkill(enemy, pattern.getActionSkillId())) {
                continue;
            }
            if (checkCondition(pattern, enemy, context)
                    && random.nextInt(100) < nullToZero(pattern.getActivationRate())) {
                selectedPattern = pattern;
                break;
            }
        }

        int skillId = (selectedPattern != null) ? selectedPattern.getActionSkillId() : MonsterMaster.SKILL_ID_ATTACK;
        String policy = (selectedPattern != null) ? selectedPattern.getTargetPolicy() : "RANDOM";

        return new AIResult(skillId, selectTarget(enemy, policy, context));
    }

    private boolean canUseSkill(BattleMonster enemy, Integer skillId) {
        if (skillId == null || enemy.getSkills() == null) return false;
        return enemy.getSkills().stream()
                .filter(s -> s.getSkillMaster().getId() == skillId)
                .anyMatch(BattleSkill::canUse);
    }

    /**
     * 条件判定
     */
    private boolean checkCondition(EnemyActionPattern pattern, BattleMonster enemy, BattleContext context) {
        String type = pattern.getConditionType();
        int value = nullToZero(pattern.getConditionValue());
        int currentTurn = context.getTurnCount();

        if (type == null) return false;
        switch (type) {
            case "ALWAYS":
                return true;
            case "TURN_EQ":
                return currentTurn == value;
            case "TURN_LESS":
                return currentTurn < value;
            case "TURN_GREATER":
                return currentTurn > value;
            case "TURN_MOD_3":
                return currentTurn % 3 == 0;
            case "TURN_MOD_4":
                return currentTurn % 4 == 0;
            case "HP_UNDER":
                if (enemy.getMaxHp() <= 0) return false;
                double hpPercent = (double) enemy.getCurrentHp() / enemy.getMaxHp() * 100;
                return hpPercent <= value;
            default:
                return false;
        }
    }

    /**
     * ターゲット選択
     */
    private BattleMonster selectTarget(BattleMonster actor, String policy, BattleContext context) {
        List<BattleMonster> players = context.getPlayerParty().getLivingMembers();
        List<BattleMonster> allies = context.getEnemyParty().getLivingMembers(); // 敵から見た味方

        if (players.isEmpty()) return actor;

        BattleMonster defaultTarget = players.get(random.nextInt(players.size()));
        if (policy == null) return defaultTarget;

        switch (policy) {
            case "LOW_HP":
                return players.stream().min(Comparator.comparingInt(BattleMonster::getCurrentHp)).orElse(defaultTarget);
            case "HIGH_HP":
                return players.stream().max(Comparator.comparingInt(BattleMonster::getCurrentHp)).orElse(defaultTarget);
            case "PLAYER":
                // 主人公(パーティ先頭)が生きていれば主人公、倒れていれば生きている先頭
                BattleMonster hero = context.getPlayerParty().getParty().get(0);
                return hero.isAlive() ? hero : players.get(0);
            case "ALLY_LOW_HP":
                // HPの割合が最も低い味方（敵同士）
                return allies.stream()
                        .min(Comparator.comparingDouble(m -> (double) m.getCurrentHp() / Math.max(1, m.getMaxHp())))
                        .orElse(actor);
            case "SELF":
                return actor;
            case "RANDOM":
            default:
                return defaultTarget;
        }
    }

    private static int nullToZero(Integer value) {
        return value != null ? value : 0;
    }

    @Data
    @AllArgsConstructor
    public static class AIResult {
        private int skillId;
        private BattleMonster target;
    }
}
