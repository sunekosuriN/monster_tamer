package com.example.demo.balance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.example.demo.entity.MonsterMaster;
import com.example.demo.entity.SkillMaster;
import com.example.demo.model.BattleContext;
import com.example.demo.model.BattleMonster;
import com.example.demo.model.BattleSkill;
import com.example.demo.model.GameState;
import com.example.demo.model.PlayerCommand;
import com.example.demo.service.BattleService;
import com.example.demo.service.HeroService;

/**
 * バランス確認用に、それなりに考えて遊ぶ自動プレイヤー。
 * みね打ちで強い敵を仲間にし、強い技を覚え、ポイントで主人公を強化する。
 */
public class AutoPlayer {

    public static class Result {
        public String end;
        public int lastFloor;
        public int tames;
        public int turns;
        public Map<Integer, Integer> turnsByFloor = new TreeMap<>();
        public String deathCause = "";
        public List<String> party = new ArrayList<>();
    }

    private final BattleService battle;
    private final HeroService hero;
    private final GameState state;
    private final boolean useTame;

    public AutoPlayer(BattleService battle, HeroService hero, GameState state, boolean useTame) {
        this.battle = battle;
        this.hero = hero;
        this.state = state;
        this.useTame = useTame;
    }

    public Result play() {
        Result r = new Result();
        String next = "/battle";
        int guard = 0;
        while (guard++ < 40) {
            if (next.equals("/rest")) {
                battle.restAtSpring();
                next = "/battle";
            }
            if (!next.equals("/battle")) break;
            BattleContext ctx = battle.startBattle();
            int floor = ctx.getCurrentFloor();
            r.lastFloor = floor;
            StringBuilder entry = new StringBuilder();
            for (BattleMonster m : ctx.getPlayerParty().getParty()) entry.append(" #").append(m.getId()).append("(").append(m.getCurrentHp()).append("/").append(m.getMaxHp()).append(" a").append(m.getCurrentAttack()).append(")");
            int t = 0;
            boolean verbose = floor == Integer.getInteger("traceFloor", -1) && TRACED.incrementAndGet() <= Integer.getInteger("traces", 2);
            if (verbose) {
                trace("---- trace floor " + floor);
                for (BattleMonster m : ctx.getPlayerParty().getParty()) trace("  P " + desc(m));
                for (BattleMonster m : ctx.getEnemyParty().getParty()) trace("  E " + desc(m));
            }
            while (!ctx.isBattleOver() && t < 200) {
                ctx = battle.processTurn(decide(ctx));
                if (verbose) {
                    trace("  turn " + t);
                    ctx.getLogs().forEach(l -> trace("    " + l));
                }
                t++;
            }
            r.turns += t;
            r.turnsByFloor.put(floor, t);
            if (!ctx.isBattleOver()) {
                r.end = "stuck";
                r.deathCause = "STUCK " + enemyNames(ctx);
                return r;
            }
            if (!ctx.isVictory() && Boolean.getBoolean("lossInfo")) {
                StringBuilder sb = new StringBuilder("LOSS f" + floor + " t" + t + " enemies:");
                for (BattleMonster m : ctx.getEnemyParty().getParty()) sb.append(" #").append(m.getId()).append(" ").append(m.getCurrentHp()).append("/").append(m.getMaxHp()).append(" ar").append(m.getCurrentArmor());
                sb.append(" | entry party:").append(entry);
                System.out.println(sb);
            }
            if (ctx.isVictory()) {
                claimReward(ctx, r);
            } else {
                r.deathCause = enemyNames(ctx);
            }
            next = battle.finishBattle();
            if (next.equals("/floor_clear")) {
                spendPoints();
                next = state.getNextPage();
            }
        }
        r.end = next;
        state.getPlayerParty().getParty().forEach(m -> r.party.add("#" + m.getId()));
        return r;
    }

    private static final java.util.concurrent.atomic.AtomicInteger TRACED = new java.util.concurrent.atomic.AtomicInteger();

    private static void trace(String line) {
        try {
            java.nio.file.Files.writeString(java.nio.file.Path.of("target", "sim_trace.txt"), line + "\n",
                    java.nio.charset.StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static String desc(BattleMonster m) {
        return m.getName() + " hp" + m.getCurrentHp() + "/" + m.getMaxHp() + " ar" + m.getCurrentArmor() + " atk" + m.getCurrentAttack()
                + " spd" + m.getCurrentSpeed() + " " + m.getSkills().stream().map(s -> s.getSkillMaster().getName()).toList();
    }

    private String enemyNames(BattleContext ctx) {
        return String.join("+", ctx.getEnemyParty().getParty().stream().map(m -> "#" + m.getId()).toList());
    }

    private void spendPoints() {
        HeroService.Stat[] order = { HeroService.Stat.ATTACK, HeroService.Stat.HP, HeroService.Stat.ATTACK,
                HeroService.Stat.ARMOR, HeroService.Stat.SPEED };
        int i = 0;
        while (state.getUpgradePoints() > 0) {
            hero.upgrade(state, order[i++ % order.length]);
        }
    }

    // ---------- 報酬 ----------

    private void claimReward(BattleContext ctx, Result r) {
        if (ctx.isTamed()) {
            List<BattleMonster> enemies = ctx.getEnemyParty().getParty();
            int best = -1;
            for (int i = 0; i < enemies.size(); i++) {
                if (enemies.get(i).isTameable() && (best < 0 || power(enemies.get(i)) > power(enemies.get(best)))) best = i;
            }
            if (best < 0) return;
            List<BattleMonster> party = state.getPlayerParty().getParty();
            if (party.size() < GameState.MAX_PARTY_SIZE) {
                battle.recruitEnemy(best, null);
                r.tames++;
            } else {
                int weakest = 1;
                for (int i = 2; i < party.size(); i++) if (power(party.get(i)) < power(party.get(weakest))) weakest = i;
                if (power(enemies.get(best)) > power(party.get(weakest))) {
                    battle.recruitEnemy(best, weakest);
                    r.tames++;
                }
            }
        } else if (ctx.getRewardSkills() != null && !ctx.getRewardSkills().isEmpty()) {
            BattleMonster h = state.getPlayerParty().getParty().get(0);
            SkillMaster bestSkill = ctx.getRewardSkills().stream()
                    .filter(s -> !"SUICIDE_ATTACK".equals(s.getEffectType()))
                    .max(Comparator.comparingInt(s -> skillScore(h, s))).orElse(null);
            if (bestSkill == null) return;
            List<BattleSkill> learned = h.getSkills().stream().filter(s -> !isBasic(s.getSkillMaster().getId())).toList();
            Integer discard = null;
            if (learned.size() >= BattleService.MAX_HERO_SKILLS) {
                BattleSkill worst = learned.stream().filter(s -> s.getSkillMaster().getId() != 911)
                        .min(Comparator.comparingInt(s -> skillScore(h, s.getSkillMaster()))).orElse(null);
                if (worst == null || skillScore(h, worst.getSkillMaster()) >= skillScore(h, bestSkill)) return;
                discard = worst.getSkillMaster().getId();
            }
            battle.learnSkill(bestSkill.getId(), discard);
        }
    }

    private static int power(BattleMonster m) {
        if (m.isPlayerSide() && !m.isAlive()) return 0; // 倒れている仲間は入れ替え候補
        return m.getMaxHp() + m.getMaxArmor() + m.getBaseAttack() * 5;
    }

    private static boolean isBasic(int id) {
        return id == MonsterMaster.SKILL_ID_ATTACK || id == MonsterMaster.SKILL_ID_DEFENSE;
    }

    private int skillScore(BattleMonster user, SkillMaster s) {
        int dmg = estimateDamage(user, s);
        if (dmg > 0) return dmg * ("ENEMY_ALL".equals(s.getTargetType()) ? 2 : 1);
        if ("HEAL".equals(s.getEffectType())) return s.getDamageValue() * ("ALLY_ALL".equals(s.getTargetType()) ? 2 : 1);
        return 1;
    }

    // ---------- 戦闘の命令 ----------

    private List<PlayerCommand> decide(BattleContext ctx) {
        List<PlayerCommand> cmds = new ArrayList<>();
        List<BattleMonster> allies = ctx.getPlayerParty().getParty();
        List<BattleMonster> enemies = ctx.getEnemyParty().getParty();
        boolean boss = ctx.isBossBattle();

        // 仲間にしたい敵
        int tameTarget = useTame ? chooseTameTarget(ctx) : -1;

        for (int i = 0; i < allies.size(); i++) {
            BattleMonster a = allies.get(i);
            if (!a.isAlive()) continue;

            // ボスの初手は全体攻撃が来るので防御
            if (boss && ctx.getTurnCount() == 1) {
                cmds.add(cmd(i, MonsterMaster.SKILL_ID_DEFENSE, null));
                continue;
            }

            // 回復
            BattleSkill heal = usable(a, s -> "HEAL".equals(s.getEffectType()));
            BattleMonster hurt = allies.stream().filter(BattleMonster::isAlive)
                    .min(Comparator.comparingDouble(m -> (double) m.getCurrentHp() / m.getMaxHp())).orElse(null);
            if (heal != null && hurt != null && hurt.getCurrentHp() * 100 / hurt.getMaxHp() < 40) {
                String tt = heal.getSkillMaster().getTargetType();
                boolean self = "SELF".equals(tt);
                if (!self || hurt == a) {
                    cmds.add(cmd(i, heal.getSkillMaster().getId(), self ? null : allies.indexOf(hurt)));
                    continue;
                }
            }

            // みね打ち
            if (i == 0 && tameTarget >= 0) {
                BattleMonster t = enemies.get(tameTarget);
                BattleSkill mine = usable(a, s -> s.getId() == 911);
                if (mine != null && t.getCurrentArmor() == 0 && t.getCurrentHp() <= a.getCurrentAttack() + 1) {
                    cmds.add(cmd(0, 911, tameTarget));
                    continue;
                }
            }

            // 攻撃力アップ: まだ上がっておらず、敵がまだ硬い時に使う
            BattleSkill buff = usable(a, s -> "BUFF".equals(s.getEffectType()) && s.getChangeAtk() > 100
                    && ("SELF".equals(s.getTargetType()) || "ALLY_ALL".equals(s.getTargetType())));
            int enemyHpTotal = enemies.stream().filter(BattleMonster::isAlive).mapToInt(AutoPlayer::effHp).sum();
            if (buff != null && a.getCurrentAttack() <= a.getBaseAttack() && enemyHpTotal > a.getCurrentAttack() * 6) {
                cmds.add(cmd(i, buff.getSkillMaster().getId(), null));
                continue;
            }

            // 攻撃: 仲間にしたい敵を倒しきらない範囲で、一番ダメージの大きい技
            PlayerCommand best = null;
            int bestScore = 0;
            for (BattleSkill bs : a.getSkills()) {
                if (!bs.canUse()) continue;
                SkillMaster s = bs.getSkillMaster();
                if ("SUICIDE_ATTACK".equals(s.getEffectType()) || s.getId() == 911) continue;
                int dmg = estimateDamage(a, s);
                if (dmg <= 0) continue;
                boolean all = "ENEMY_ALL".equals(s.getTargetType());
                for (int e = 0; e < enemies.size(); e++) {
                    BattleMonster en = enemies.get(e);
                    if (!en.isAlive()) continue;
                    int score;
                    if (all) {
                        if (tameTarget >= 0 && wouldOverkill(enemies.get(tameTarget), dmg, s)) continue;
                        score = 0;
                        for (BattleMonster x : enemies) if (x.isAlive()) score += Math.min(dmg, effHp(x));
                    } else {
                        if (e == tameTarget && wouldOverkill(en, dmg, s)) continue;
                        score = Math.min(dmg, effHp(en)) * 10 / 10;
                        if (dmg >= effHp(en)) score += 50; // とどめを優先
                    }
                    if (s.getMaxUses() > 0) score = score * 9 / 10; // 回数制限のある技は少し控えめに
                    if (score > bestScore) {
                        bestScore = score;
                        best = cmd(i, s.getId(), e);
                    }
                }
            }
            cmds.add(best != null ? best : cmd(i, MonsterMaster.SKILL_ID_DEFENSE, null));
        }
        return cmds;
    }

    private int chooseTameTarget(BattleContext ctx) {
        BattleMonster h = ctx.getPlayerParty().getParty().get(0);
        if (!h.isAlive() || usable(h, s -> s.getId() == 911) == null) return -1;
        List<BattleMonster> party = state.getPlayerParty().getParty();
        int weakest = Integer.MAX_VALUE;
        if (party.size() >= GameState.MAX_PARTY_SIZE) {
            for (int i = 1; i < party.size(); i++) weakest = Math.min(weakest, power(party.get(i)));
        } else {
            weakest = 0;
        }
        List<BattleMonster> enemies = ctx.getEnemyParty().getParty();
        int best = -1;
        for (int i = 0; i < enemies.size(); i++) {
            BattleMonster e = enemies.get(i);
            if (!e.isAlive() || ctx.isBossBattle()) continue;
            if (power(e) <= weakest) continue;
            if (best < 0 || power(e) > power(enemies.get(best))) best = i;
        }
        return best;
    }

    private static int effHp(BattleMonster m) {
        return Math.max(0, m.getCurrentHp()) + m.getCurrentArmor();
    }

    private static boolean wouldOverkill(BattleMonster t, int dmg, SkillMaster s) {
        int factor = "ATK_ARMOR".equals(s.getEffectType()) ? 2 : 1;
        int d = t.isGuarding() ? dmg / 2 : dmg;
        int afterArmor = t.getCurrentArmor() >= d * factor ? 0 : d - (t.getCurrentArmor() + factor - 1) / factor;
        return t.getCurrentHp() - afterArmor < 1;
    }

    private static int estimateDamage(BattleMonster a, SkillMaster s) {
        int atk = a.getCurrentAttack();
        int v = s.getDamageValue();
        int m = Math.max(1, s.getDamageMultiplier());
        return switch (s.getEffectType()) {
            case "BASIC_ATTACK" -> atk * m;
            case "ATK", "ATK_HEAL", "ATK_ARMOR" -> atk + v;
            case "ATK_MULTI" -> (atk + v) * m;
            case "ATK_RATIO_SPD" -> atk + a.getCurrentSpeed() * m;
            case "ATK_RATIO_ARMOR" -> atk + a.getCurrentArmor() * m;
            default -> 0;
        };
    }

    private interface SkillFilter {
        boolean test(SkillMaster s);
    }

    private static BattleSkill usable(BattleMonster m, SkillFilter f) {
        return m.getSkills().stream().filter(s -> s.canUse() && f.test(s.getSkillMaster())).findFirst().orElse(null);
    }

    private static PlayerCommand cmd(int actor, int skill, Integer target) {
        PlayerCommand c = new PlayerCommand();
        c.setActorIndex(actor);
        c.setSkillId(skill);
        c.setTargetIndex(target);
        return c;
    }
}
