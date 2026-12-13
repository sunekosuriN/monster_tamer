package com.example.demo.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.demo.entity.EnemyParty;
import com.example.demo.entity.MonsterMaster;
import com.example.demo.entity.SkillMaster;
import com.example.demo.model.BattleContext;
import com.example.demo.model.BattleMonster;
import com.example.demo.model.BattleSkill;
import com.example.demo.model.GameState;
import com.example.demo.model.PlayerCommand;
import com.example.demo.repository.MonsterMasterRepository;
import com.example.demo.repository.SkillMasterRepository;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 戦闘の進行（敵の生成、ターン処理、勝敗判定、報酬、次の階層への移動）を担当する。
 *
 * 1ターンの流れ（仕様書）:
 *   味方全員の命令 → 敵全員の行動決定 → 素早さ順に並べる → 順番に行動
 */
@Service
public class BattleService {

    /** 主人公が覚えられる技の上限（通常攻撃・防御は数えない） */
    public static final int MAX_HERO_SKILLS = 5;

    /** 卵イベントの卵と、卵を壊すと現れる黒龍のモンスターID */
    public static final int EGG_MONSTER_ID = 20;
    public static final int BLACK_DRAGON_MONSTER_ID = 21;

    @Autowired
    private MonsterMasterRepository monsterRepository;

    @Autowired
    private SkillMasterRepository skillRepository;

    @Autowired
    private MessageService messageService;

    @Autowired
    private GameState gameState;

    @Autowired
    private EnemyAIService enemyAIService;

    @Autowired
    private SkillEngineService skillEngine;

    @Autowired
    private DungeonService dungeonService;

    @Autowired
    private HeroService heroService;

    /** ボス層の手前で卵が出現する確率(%)（仕様書: 低確率で卵が出現し、壊すと黒龍が襲い掛かってくる） */
    @Value("${game.event.egg-chance:10}")
    private int eggChance;

    private final Random random = new Random();

    /**
     * 戦闘開始処理。
     * 戦闘中にページを再読み込みした場合は、新しい敵を作らずに今の戦闘を返す。
     * @return 戦闘状態。主人公がいない場合は null
     */
    public BattleContext startBattle() {
        if (!gameState.hasHero()) {
            return null;
        }
        BattleContext existing = gameState.getCurrentBattleContext();
        if (existing != null) {
            return existing;
        }

        BattleContext context = new BattleContext();
        int floor = gameState.getCurrentFloor();
        context.setCurrentFloor(floor);
        context.setPlayerParty(gameState.getPlayerParty());
        context.setBossBattle(dungeonService.isBossFloor(floor));

        context.setAreaName(dungeonService.areaName(floor));

        // ボス層の手前では、低確率で卵が出現する
        if (floor == GameState.MAX_FLOOR - 1 && random.nextInt(100) < eggChance) {
            addEnemyIfExists(context, EGG_MONSTER_ID);
            context.setEggEvent(!context.getEnemyParty().getParty().isEmpty());
        }

        EnemyParty chosenParty = context.isEggEvent() ? null : dungeonService.chooseEnemyParty(floor);
        if (chosenParty != null) {
            addEnemyIfExists(context, chosenParty.getMonsterLeftId());
            addEnemyIfExists(context, chosenParty.getMonsterCenterId());
            addEnemyIfExists(context, chosenParty.getMonsterRightId());
        }
        if (context.getEnemyParty().getParty().isEmpty()) {
            createRandomEnemyForDebug(context);
        }

        context.clearLogs();
        context.addLog(messageService.getMessage("battle.log.floor_arrive", floor, context.getAreaName()));
        String enemyNames = context.getEnemyParty().getParty().stream()
                .map(BattleMonster::getName)
                .collect(Collectors.joining("、"));
        context.addLog(messageService.getMessage("battle.log.encounter", enemyNames));
        if (context.isBossBattle()) {
            context.addLog(messageService.getMessage("battle.log.boss_hint"));
        } else if (context.isEggEvent()) {
            context.addLog(messageService.getMessage("battle.log.egg_hint"));
        }

        gameState.setCurrentBattleContext(context);
        return context;
    }

    /**
     * 1ターン分の処理。
     * @param commands 生きている味方それぞれの命令。命令が無い味方は通常攻撃する。
     */
    public BattleContext processTurn(List<PlayerCommand> commands) {
        BattleContext context = gameState.getCurrentBattleContext();
        if (context == null || context.isBattleOver()) {
            return context;
        }
        context.clearLogs();

        Map<Integer, PlayerCommand> commandByActor = new LinkedHashMap<>();
        if (commands != null) {
            for (PlayerCommand c : commands) {
                commandByActor.put(c.getActorIndex(), c);
            }
        }

        List<ActionUnit> actions = new ArrayList<>();

        // 1. 味方全員の行動
        List<BattleMonster> allies = context.getPlayerParty().getParty();
        for (int i = 0; i < allies.size(); i++) {
            BattleMonster ally = allies.get(i);
            if (!ally.isAlive()) continue;
            PlayerCommand command = commandByActor.get(i);
            int skillId = command != null ? command.getSkillId() : MonsterMaster.SKILL_ID_ATTACK;
            Integer targetIndex = command != null ? command.getTargetIndex() : null;
            BattleMonster target = resolveTarget(context, ally, skillId, targetIndex);
            actions.add(new ActionUnit(ally, target, skillId));
        }

        // 2. 敵全員の行動（AIが決定）
        for (BattleMonster enemy : context.getEnemyParty().getLivingMembers()) {
            EnemyAIService.AIResult aiResult = enemyAIService.decideAction(enemy, context);
            actions.add(new ActionUnit(enemy, aiResult.getTarget(), aiResult.getSkillId()));
        }

        // 3. 素早さ順に並べる（同じ素早さの場合はランダム）。防御は素早さに関係なく最初に行う
        Collections.shuffle(actions, random);
        actions.sort(Comparator.comparingInt((ActionUnit a) -> a.getSkillId() == MonsterMaster.SKILL_ID_DEFENSE ? 0 : 1)
                .thenComparing(Comparator.comparingInt((ActionUnit a) -> a.getAttacker().getCurrentSpeed()).reversed()));

        // 4. 順番に行動
        for (ActionUnit action : actions) {
            BattleMonster attacker = action.getAttacker();
            if (!attacker.isAlive() || context.isBattleOver()) continue;

            // 防御の効果は「次の自分の行動まで」
            attacker.setGuarding(false);
            skillEngine.executeSkill(attacker, action.getTarget(), action.getSkillId(), context);

            if (updateBattleStatus(context)) break;
        }

        // 5. ターン終了: ステータス変化の残りターンを進める
        if (!context.isBattleOver()) {
            List<BattleMonster> everyone = new ArrayList<>(context.getPlayerParty().getLivingMembers());
            everyone.addAll(context.getEnemyParty().getLivingMembers());
            for (BattleMonster m : everyone) {
                if (m.tickStatusChanges()) {
                    context.addLog(messageService.getMessage("battle.log.revert", m.getName()));
                }
            }
        }

        context.setTurnCount(context.getTurnCount() + 1);
        return context;
    }

    /**
     * 命令のターゲット番号を、実際のモンスターに変換する。
     * 範囲や生死のチェックは SkillEngineService 側で行う。
     */
    private BattleMonster resolveTarget(BattleContext context, BattleMonster actor, int skillId, Integer index) {
        if (index == null) return null;
        String type = actor.getSkills().stream()
                .filter(s -> s.getSkillMaster().getId() == skillId)
                .map(s -> s.getSkillMaster().getTargetType())
                .findFirst()
                .orElse("ENEMY");
        boolean targetsAlly = type != null && type.startsWith("ALLY");
        List<BattleMonster> side = targetsAlly ? context.getPlayerParty().getParty() : context.getEnemyParty().getParty();
        return (index >= 0 && index < side.size()) ? side.get(index) : null;
    }

    /**
     * 勝敗判定
     * @return 戦闘が終わったら true
     */
    private boolean updateBattleStatus(BattleContext context) {
        if (context.getPlayerParty().isAllDead()) {
            context.setBattleOver(true);
            context.setVictory(false);
            context.addLog(messageService.getMessage("battle.result.defeat_msg"));
            return true;
        }
        if (context.getEnemyParty().isAllDead() && hatchBlackDragon(context)) {
            return false;
        }
        if (context.getEnemyParty().isAllDead()) {
            context.setBattleOver(true);
            context.setVictory(true);
            context.addLog(messageService.getMessage("battle.result.victory_msg"));

            List<BattleMonster> tameables = context.getEnemyParty().getParty().stream()
                    .filter(BattleMonster::isTameable)
                    .toList();
            if (!tameables.isEmpty()) {
                // 報酬: 仲間にする
                context.setTamed(true);
                tameables.forEach(m -> context.addLog(messageService.getMessage("battle.log.tamed", m.getName())));
            } else {
                // 報酬: 倒した敵の技を1つ習得する
                context.setRewardSkills(collectRewardSkills(context));
            }
            return true;
        }
        return false;
    }

    /**
     * 卵イベント: 卵を仲間にせず壊してしまったら、黒龍が襲い掛かってくる（戦闘はそのまま続く）
     * @return 黒龍が現れたら true
     */
    private boolean hatchBlackDragon(BattleContext context) {
        if (!context.isEggEvent()) return false;
        boolean eggBroken = context.getEnemyParty().getParty().stream()
                .anyMatch(m -> m.getId() == EGG_MONSTER_ID && !m.isTameable());
        if (!eggBroken) return false;

        context.setEggEvent(false);
        context.getEnemyParty().getParty().clear();
        addEnemyIfExists(context, BLACK_DRAGON_MONSTER_ID);
        if (context.getEnemyParty().getParty().isEmpty()) return false;
        context.addLog(messageService.getMessage("battle.log.black_dragon",
                context.getEnemyParty().getParty().get(0).getName()));
        return true;
    }

    /** 倒した敵が持っていた技のうち、主人公がまだ覚えていないもの */
    private List<SkillMaster> collectRewardSkills(BattleContext context) {
        BattleMonster hero = context.getPlayerParty().getParty().get(0);
        Set<Integer> known = hero.getSkills().stream()
                .map(s -> s.getSkillMaster().getId())
                .collect(Collectors.toSet());
        Map<Integer, SkillMaster> result = new LinkedHashMap<>();
        for (BattleMonster enemy : context.getEnemyParty().getParty()) {
            for (BattleSkill s : enemy.getSkills()) {
                SkillMaster m = s.getSkillMaster();
                if (!isBasicSkill(m.getId()) && !known.contains(m.getId())) {
                    result.putIfAbsent(m.getId(), m);
                }
            }
        }
        return new ArrayList<>(result.values());
    }

    /**
     * 敵を仲間にする
     * @param enemyIndex 仲間にする敵の位置
     * @param swapIndex  パーティが満員の時に外す味方の位置（主人公=0は外せない）
     */
    public BattleContext recruitEnemy(Integer enemyIndex, Integer swapIndex) {
        BattleContext context = gameState.getCurrentBattleContext();
        if (context == null || !context.isBattleOver() || !context.isVictory()
                || !context.isTamed() || context.isRewardClaimed()) {
            return context;
        }
        context.clearLogs();

        List<BattleMonster> enemies = context.getEnemyParty().getParty();
        BattleMonster candidate = null;
        if (enemyIndex != null && enemyIndex >= 0 && enemyIndex < enemies.size()
                && enemies.get(enemyIndex).isTameable()) {
            candidate = enemies.get(enemyIndex);
        }
        if (candidate == null) {
            candidate = enemies.stream().filter(BattleMonster::isTameable).findFirst().orElse(null);
        }
        if (candidate == null) return context;

        boolean joined;
        if (gameState.getPlayerParty().getParty().size() < GameState.MAX_PARTY_SIZE) {
            joined = gameState.addMonsterIfPossible(candidate);
            if (joined) {
                context.addLog(messageService.getMessage("battle.log.join", candidate.getName()));
            }
        } else if (swapIndex != null) {
            BattleMonster removed = gameState.replaceMonster(swapIndex, candidate);
            joined = removed != null;
            if (joined) {
                context.addLog(messageService.getMessage("battle.log.swap", removed.getName(), candidate.getName()));
            } else {
                context.addLog(messageService.getMessage("error.cannot.remove.hero"));
            }
        } else {
            joined = false;
            context.setPartyFull(true);
            context.addLog(messageService.getMessage("battle.log.full"));
        }

        if (joined) {
            candidate.fullyRecover();
            enemies.remove(candidate);
            context.setPartyFull(false);
            context.setRewardClaimed(true);
        }
        return context;
    }

    /**
     * 報酬の技を主人公が習得する
     * @param skillId        習得する技
     * @param discardSkillId 技が上限の時に忘れる技
     */
    public BattleContext learnSkill(int skillId, Integer discardSkillId) {
        BattleContext context = gameState.getCurrentBattleContext();
        if (context == null || !context.isBattleOver() || !context.isVictory()
                || context.isTamed() || context.isRewardClaimed()) {
            return context;
        }
        context.clearLogs();

        SkillMaster reward = context.getRewardSkills().stream()
                .filter(s -> s.getId() == skillId)
                .findFirst()
                .orElse(null);
        if (reward == null) return context;

        BattleMonster hero = context.getPlayerParty().getParty().get(0);
        long learned = hero.getSkills().stream().filter(s -> !isBasicSkill(s.getSkillMaster().getId())).count();

        if (learned >= MAX_HERO_SKILLS) {
            BattleSkill discard = discardSkillId == null ? null : hero.getSkills().stream()
                    .filter(s -> s.getSkillMaster().getId() == discardSkillId && !isBasicSkill(discardSkillId))
                    .findFirst()
                    .orElse(null);
            if (discard == null) {
                context.addLog(messageService.getMessage("battle.log.skill_full"));
                return context;
            }
            hero.getSkills().remove(discard);
            context.addLog(messageService.getMessage("battle.log.forget", hero.getName(), discard.getSkillMaster().getName()));
        }

        hero.getSkills().add(new BattleSkill(reward));
        context.addLog(messageService.getMessage("battle.log.learn", hero.getName(), reward.getName()));
        context.setRewardClaimed(true);
        return context;
    }

    /**
     * 戦闘を終えて次の画面へ進む
     * @return 次に開く画面のURL
     */
    public String finishBattle() {
        BattleContext context = gameState.getCurrentBattleContext();
        if (!gameState.hasHero()) return "/";
        if (context == null || !context.isBattleOver()) return "/battle";

        gameState.setCurrentBattleContext(null);

        if (!context.isVictory()) {
            return "/game_over";
        }

        // 仕様書: 戦闘後にバフ・デバフ解除、アーマーをmaxArmorに戻し、技の使用回数をリセット（HPは持ち越し）
        gameState.getPlayerParty().getParty().forEach(BattleMonster::cleanupAfterBattle);

        int floor = gameState.getCurrentFloor();
        if (dungeonService.isBossFloor(floor)) {
            gameState.setCleared(true);
            return "/game_clear";
        }

        // 層をクリアしたので強化ポイントを獲得し、層クリア画面（ステータス強化）へ
        gameState.advanceFloor();
        gameState.setUpgradePoints(gameState.getUpgradePoints() + heroService.getPointsPerFloor());
        heroService.growAllies(gameState);
        gameState.setLastClearedFloor(floor);
        if (dungeonService.hasRestAfter(floor)) {
            gameState.setRestPending(true);
            gameState.setNextPage("/rest");
        } else {
            gameState.setNextPage("/battle");
        }
        return "/floor_clear";
    }

    /**
     * 休憩層（癒しの泉）: パーティのHPを全回復し、倒れた仲間も蘇生する。1回の休憩につき1度だけ。
     */
    public boolean restAtSpring() {
        if (!gameState.isRestPending()) return false;
        gameState.getPlayerParty().getParty().forEach(BattleMonster::fullyRecover);
        gameState.setRestPending(false);
        return true;
    }

    // --- 内部ヘルパー ---

    private static boolean isBasicSkill(int skillId) {
        return skillId == MonsterMaster.SKILL_ID_ATTACK || skillId == MonsterMaster.SKILL_ID_DEFENSE;
    }

    private void addEnemyIfExists(BattleContext context, Integer monsterId) {
        if (monsterId == null || monsterId <= 0) return;
        monsterRepository.findById(monsterId).ifPresent(master -> {
            // 技1〜3 + 通常攻撃・防御 + 行動パターンで使う技
            Set<Integer> skillIds = new LinkedHashSet<>(master.getSkillIdList());
            skillIds.addAll(enemyAIService.getPatternSkillIds(master.getId()));
            List<BattleSkill> skills = skillRepository.findAllById(skillIds)
                    .stream().map(BattleSkill::new).collect(Collectors.toCollection(ArrayList::new));
            context.getEnemyParty().addParty(new BattleMonster(master, skills, false));
        });
    }

    private void createRandomEnemyForDebug(BattleContext context) {
        List<MonsterMaster> all = monsterRepository.findAll().stream()
                .filter(m -> m.getId() != GameState.HERO_MONSTER_ID)
                .toList();
        if (!all.isEmpty()) {
            addEnemyIfExists(context, all.get(random.nextInt(all.size())).getId());
        }
    }

    @Getter
    @AllArgsConstructor
    private static class ActionUnit {
        private final BattleMonster attacker;
        private final BattleMonster target;
        private final int skillId;
    }
}
