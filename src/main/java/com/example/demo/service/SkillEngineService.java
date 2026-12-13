package com.example.demo.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.example.demo.entity.SkillMaster;
import com.example.demo.model.BattleContext;
import com.example.demo.model.BattleMonster;
import com.example.demo.model.BattleSkill;

/**
 * スキルの効果計算、ターゲット解決、適用を行う実行エンジン
 *
 * 仕様書のダメージ計算:
 *   ダメージ = 自身の攻撃力 + 技ダメージ（通常攻撃は攻撃力そのもの）
 *   → アーマーから先に減らし、残りをHPから減らす。防御中は半分。
 * 乱数は使わない（HPをぴったり0にして仲間にする遊びのため、ダメージは読めるようにする）。
 */
@Service
public class SkillEngineService {

    /** みね打ち: この技で倒した敵はHPがぴったり0で止まり、仲間にできる */
    public static final int SKILL_ID_MINE_UCHI = 911;

    /** 回復量が設定されていない回復技は最大HPのこの割合(%)を回復する */
    private static final int DEFAULT_HEAL_PERCENT = 30;

    @Autowired
    private MessageService messageService;

    /**
     * スキルを実行し、結果をContextに反映する
     */
    public void executeSkill(BattleMonster attacker, BattleMonster primaryTarget, int skillId, BattleContext context) {
        BattleSkill skill = attacker.getSkills() == null ? null : attacker.getSkills().stream()
                .filter(s -> s.getSkillMaster().getId() == skillId)
                .findFirst()
                .orElse(null);

        if (skill == null) {
            context.addLog(messageService.getMessage("battle.log.miss", attacker.getName()));
            return;
        }
        SkillMaster master = skill.getSkillMaster();
        if (!skill.canUse()) {
            context.addLog(messageService.getMessage("battle.log.no_uses", attacker.getName(), master.getName()));
            return;
        }

        List<BattleMonster> targets = resolveSkillTargets(attacker, primaryTarget, master, context);
        context.addLog(messageService.getMessage("battle.log.use_skill", attacker.getName(), master.getName()));
        skill.consume();

        if (targets.isEmpty()) {
            context.addLog(messageService.getMessage("battle.log.no_target"));
            return;
        }

        String type = master.getEffectType() == null ? "" : master.getEffectType();

        // 自爆技は、自分が倒れる前の (HP + アーマー) から威力を決める
        int suicidePower = 0;
        if ("SUICIDE_ATTACK".equals(type)) {
            int base = Math.max(0, attacker.getCurrentHp()) + attacker.getCurrentArmor();
            suicidePower = base * Math.max(1, master.getDamageMultiplier());
        }

        for (BattleMonster target : targets) {
            boolean isResurrection = "RESURRECTION".equals(type);
            if (!target.isAlive() && !isResurrection) {
                continue;
            }
            applyEffect(attacker, target, master, type, suicidePower, context);
        }

        if ("SUICIDE_ATTACK".equals(type) && attacker.isAlive()) {
            // 自爆した本人は仲間にできないよう HP を -1 にする
            attacker.setCurrentHp(-1);
            context.addLog(messageService.getMessage("battle.log.collapse", attacker.getName()));
        }
    }

    /**
     * 効果種別ごとの処理
     */
    private void applyEffect(BattleMonster attacker, BattleMonster target, SkillMaster skill, String type,
            int suicidePower, BattleContext context) {
        int attack = attacker.getCurrentAttack();
        int value = skill.getDamageValue();
        int multiplier = skill.getDamageMultiplier();

        switch (type) {
            case "BASIC_ATTACK":
                dealDamage(target, attack * Math.max(1, multiplier), 1, false, context);
                break;

            case "ATK":
                boolean mineUchi = skill.getId() == SKILL_ID_MINE_UCHI;
                dealDamage(target, attack + value, 1, mineUchi, context);
                break;

            case "ATK_MULTI":
                // 「Xダメージを Y回」: 1回ごとに (攻撃力 + X)
                int hits = Math.max(1, multiplier);
                for (int i = 0; i < hits && target.isAlive(); i++) {
                    dealDamage(target, attack + value, 1, false, context);
                }
                break;

            case "ATK_RATIO_SPD":
                dealDamage(target, attack + attacker.getCurrentSpeed() * Math.max(1, multiplier), 1, false, context);
                break;

            case "ATK_RATIO_ARMOR":
                dealDamage(target, attack + attacker.getCurrentArmor() * Math.max(1, multiplier), 1, false, context);
                break;

            case "ATK_ARMOR":
                // 鎧砕き: アーマーへのダメージ効率2倍
                dealDamage(target, attack + value, 2, false, context);
                break;

            case "ATK_HEAL":
                // 与えたダメージぶん自身のHPを回復
                int dealt = dealDamage(target, attack + value, 1, false, context);
                int healed = attacker.heal(dealt);
                if (healed > 0) {
                    context.addLog(messageService.getMessage("battle.log.recover", attacker.getName(), healed));
                }
                break;

            case "SUICIDE_ATTACK":
                dealDamage(target, suicidePower, 1, false, context);
                break;

            case "ATK_RESERVE_HP":
                if (target.getCurrentHp() > 1) {
                    target.setCurrentHp(1);
                    context.addLog(messageService.getMessage("battle.log.hp_one", target.getName()));
                } else {
                    context.addLog(messageService.getMessage("battle.log.nothing"));
                }
                break;

            case "HEAL":
                int healAmount = value > 0 ? value : target.getMaxHp() * DEFAULT_HEAL_PERCENT / 100;
                int recovered = target.heal(healAmount);
                context.addLog(messageService.getMessage("battle.log.recover", target.getName(), recovered));
                break;

            case "HEAL_USE":
                // 秘薬: 技の使用回数を回復する
                target.recoverSkillUses();
                context.addLog(messageService.getMessage("battle.log.skill_recover", target.getName()));
                break;

            case "BUFF":
            case "DEBUFF":
                target.applyStatus(skill.getChangeAtk(), skill.getChangeSpeed());
                if (skill.getChangeArmor() != 0) {
                    target.addArmor(skill.getChangeArmor());
                }
                String logKey = "BUFF".equals(type) ? "battle.log.buff" : "battle.log.debuff";
                context.addLog(messageService.getMessage(logKey, target.getName()));
                break;

            case "ARMOR_ADD":
                target.addArmor(skill.getChangeArmor());
                context.addLog(messageService.getMessage("battle.log.armor_up", target.getName(), skill.getChangeArmor()));
                break;

            case "ARMOR_BUFF":
                int before = target.getCurrentArmor();
                target.multiplyArmor(Math.max(1, skill.getChangeArmor()));
                context.addLog(messageService.getMessage("battle.log.armor_up", target.getName(), target.getCurrentArmor() - before));
                break;

            case "BASIC_DEFENSE":
                target.setGuarding(true);
                context.addLog(messageService.getMessage("battle.log.guard", target.getName()));
                break;

            case "RESURRECTION":
                if (!target.isAlive()) {
                    target.setCurrentHp(Math.max(1, target.getMaxHp() / 2));
                    context.addLog(messageService.getMessage("battle.log.resurrection", target.getName()));
                } else {
                    context.addLog(messageService.getMessage("battle.log.nothing"));
                }
                break;

            default:
                context.addLog(messageService.getMessage("battle.log.nothing"));
                break;
        }
    }

    /**
     * ダメージを与えてログを出す
     * @return HPに通ったダメージ
     */
    private int dealDamage(BattleMonster target, int damage, int armorFactor, boolean keepAtZero, BattleContext context) {
        int armorBefore = target.getCurrentArmor();
        int hpBefore = target.getCurrentHp();
        int hpDamage = target.applyDamage(damage, armorFactor, keepAtZero);
        int totalShown = (armorBefore - target.getCurrentArmor()) + (hpBefore - target.getCurrentHp());

        context.addLog(messageService.getMessage("battle.log.damage", target.getName(), totalShown));

        if (armorBefore > 0 && target.getCurrentArmor() == 0) {
            context.addLog(messageService.getMessage("battle.log.armor_break", target.getName()));
        }
        if (hpBefore > 0 && !target.isAlive()) {
            context.addLog(messageService.getMessage("battle.log.collapse", target.getName()));
        }
        return hpDamage;
    }

    /**
     * ターゲット範囲の解決
     */
    private List<BattleMonster> resolveSkillTargets(BattleMonster attacker, BattleMonster primaryTarget,
            SkillMaster skill, BattleContext context) {
        String targetType = skill.getTargetType() == null ? "ENEMY" : skill.getTargetType();
        List<BattleMonster> targets = new ArrayList<>();
        boolean isAttackerPlayer = attacker.isPlayerSide();

        List<BattleMonster> enemies = isAttackerPlayer ? context.getEnemyParty().getLivingMembers()
                : context.getPlayerParty().getLivingMembers();
        List<BattleMonster> allies = isAttackerPlayer ? context.getPlayerParty().getLivingMembers()
                : context.getEnemyParty().getLivingMembers();
        List<BattleMonster> allAllies = isAttackerPlayer ? context.getPlayerParty().getParty()
                : context.getEnemyParty().getParty();

        switch (targetType) {
            case "ENEMY_ALL":
                targets.addAll(enemies);
                break;

            case "ALLY_ALL":
                targets.addAll(allies);
                break;

            case "SELF":
                targets.add(attacker);
                break;

            case "ALLY":
            case "ALLY_SINGLE":
                if (primaryTarget != null && primaryTarget.isAlive()
                        && primaryTarget.isPlayerSide() == attacker.isPlayerSide()) {
                    targets.add(primaryTarget);
                } else {
                    targets.add(attacker);
                }
                break;

            case "ALLY_DEAD":
                if (primaryTarget != null && !primaryTarget.isAlive()
                        && primaryTarget.isPlayerSide() == attacker.isPlayerSide()) {
                    targets.add(primaryTarget);
                } else {
                    allAllies.stream().filter(m -> !m.isAlive()).findFirst().ifPresent(targets::add);
                }
                break;

            case "ENEMY":
            default:
                if (primaryTarget != null && primaryTarget.isAlive()
                        && primaryTarget.isPlayerSide() != attacker.isPlayerSide()) {
                    targets.add(primaryTarget);
                } else if (!enemies.isEmpty()) {
                    targets.add(enemies.get(0));
                }
                break;
        }
        return targets;
    }
}
