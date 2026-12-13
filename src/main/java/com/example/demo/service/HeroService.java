package com.example.demo.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.demo.entity.MonsterMaster;
import com.example.demo.model.BattleMonster;
import com.example.demo.model.BattleSkill;
import com.example.demo.model.GameState;
import com.example.demo.repository.MonsterMasterRepository;

/**
 * 主人公の作成と強化（仕様書の「主人公はステージをクリアするごとにポイントを取得しステータスを強化できる」）を担当する。
 *
 * 通常は application.properties の game.hero.* の能力値で「勇者」を作る。
 * game.hero.debug=true にすると、DBのデバッグ勇者（ID:99）の能力値をそのまま使う（動作確認用）。
 */
@Service
public class HeroService {

    /** 強化できるステータスと、1ポイントあたりの上昇量（仕様書: hp+5、armor+1、attack+2、speed+3） */
    public enum Stat {
        HP(5, "HP"), ARMOR(1, "アーマー"), ATTACK(2, "攻撃力"), SPEED(3, "素早さ");

        private final int amountPerPoint;
        private final String label;

        Stat(int amountPerPoint, String label) {
            this.amountPerPoint = amountPerPoint;
            this.label = label;
        }

        public int getAmountPerPoint() {
            return amountPerPoint;
        }

        public String getLabel() {
            return label;
        }
    }

    @Autowired
    private MonsterMasterRepository monsterRepository;

    @Value("${game.hero.debug:false}")
    private boolean debugHero;

    @Value("${game.hero.name:勇者}")
    private String heroName;

    @Value("${game.hero.hp:200}")
    private int heroHp;

    @Value("${game.hero.armor:20}")
    private int heroArmor;

    @Value("${game.hero.attack:20}")
    private int heroAttack;

    @Value("${game.hero.speed:20}")
    private int heroSpeed;

    /** 1つの層をクリアするたびにもらえる強化ポイント */
    @Value("${game.hero.points-per-floor:5}")
    private int pointsPerFloor;

    /** 層をクリアするたびに仲間モンスターの最大HPと攻撃力が上がる割合(%) */
    @Value("${game.ally.growth-percent:10}")
    private int allyGrowthPercent;

    public boolean isDebugHero() {
        return debugHero;
    }

    public int getPointsPerFloor() {
        return pointsPerFloor;
    }

    public int getAllyGrowthPercent() {
        return allyGrowthPercent;
    }

    /** 層クリア時の仲間モンスターの成長（主人公はポイントで強化するので対象外） */
    public void growAllies(GameState gameState) {
        if (allyGrowthPercent <= 0) return;
        List<BattleMonster> party = gameState.getPlayerParty().getParty();
        for (int i = 1; i < party.size(); i++) {
            party.get(i).grow(allyGrowthPercent);
        }
    }

    /** 1ポイントで実際に上がる量 */
    public int amountPerPoint(Stat stat) {
        return stat.getAmountPerPoint();
    }

    /**
     * 主人公を作る
     * @return 主人公。DBにID:99が無い場合は null
     */
    public BattleMonster createHero(List<BattleSkill> skills) {
        MonsterMaster master = monsterRepository.findById(GameState.HERO_MONSTER_ID).orElse(null);
        if (master == null) {
            return null;
        }
        BattleMonster hero = new BattleMonster(master, skills, true);
        if (!debugHero) {
            hero.setName(heroName);
            hero.setMaxHp(heroHp);
            hero.setCurrentHp(heroHp);
            hero.setMaxArmor(heroArmor);
            hero.setCurrentArmor(heroArmor);
            hero.setBaseAttack(heroAttack);
            hero.setCurrentAttack(heroAttack);
            hero.setBaseSpeed(heroSpeed);
            hero.setCurrentSpeed(heroSpeed);
        }
        return hero;
    }

    /**
     * 強化ポイントを1つ使って主人公のステータスを上げる（戦闘の外でのみ呼ぶ）
     * @return 強化できたら true
     */
    public boolean upgrade(GameState gameState, Stat stat) {
        if (!gameState.hasHero() || gameState.getUpgradePoints() <= 0 || stat == null) {
            return false;
        }
        BattleMonster hero = gameState.getPlayerParty().getParty().get(0);
        int amount = amountPerPoint(stat);
        switch (stat) {
            case HP -> {
                hero.setMaxHp(hero.getMaxHp() + amount);
                if (hero.isAlive()) {
                    hero.setCurrentHp(hero.getCurrentHp() + amount);
                }
            }
            case ARMOR -> {
                hero.setMaxArmor(hero.getMaxArmor() + amount);
                hero.setCurrentArmor(hero.getMaxArmor());
            }
            case ATTACK -> {
                hero.setBaseAttack(hero.getBaseAttack() + amount);
                hero.setCurrentAttack(hero.getBaseAttack());
            }
            case SPEED -> {
                hero.setBaseSpeed(hero.getBaseSpeed() + amount);
                hero.setCurrentSpeed(hero.getBaseSpeed());
            }
        }
        gameState.setUpgradePoints(gameState.getUpgradePoints() - 1);
        return true;
    }
}
