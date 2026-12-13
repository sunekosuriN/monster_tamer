package com.example.demo.model;

import java.io.Serializable;
import java.util.List;

import com.example.demo.entity.MonsterMaster;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 戦闘用のモンスター個体。
 * 仕様書のステータス仕様に合わせて、HP・アーマー・攻撃力・素早さを管理する。
 */
@Data
@NoArgsConstructor
public class BattleMonster implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 補助系の技で変化したステータスが元に戻るまでのターン数（仕様書: 3ターン後に元に戻る） */
    public static final int STATUS_CHANGE_TURNS = 3;

    /** 能力低下の下限（元の値に対する%）。重ねがけで0近くまで下がり続けないようにする */
    public static final int MIN_STATUS_PERCENT = 50;

    /** 能力上昇の上限（元の値に対する%） */
    public static final int MAX_STATUS_PERCENT = 300;

    // 基本情報
    private int id;
    private String name;

    // HP (現在値 / 最大値)
    private int maxHp;
    private int currentHp;

    // アーマー (現在値 / 最大値)
    private int maxArmor;
    private int currentArmor;

    // ステータス (バフ解除用にBase値を保持)
    private int baseAttack;
    private int currentAttack;

    private int baseSpeed;
    private int currentSpeed;

    // 攻撃力・素早さの変化が元に戻るまでの残りターン（0なら変化なし）
    private int attackChangeTurns;
    private int speedChangeTurns;

    // 防御中フラグ（次の自分の行動まで受けるダメージが半分になる）
    private boolean guarding;

    // スキルと画像
    private List<BattleSkill> skills;
    private String imageUrl;

    // 味方フラグ
    private boolean isPlayerSide;

    /**
     * コンストラクタ
     */
    public BattleMonster(MonsterMaster master, List<BattleSkill> skills, boolean isPlayerSide) {
        this.id = master.getId();
        this.name = master.getName();

        this.maxHp = master.getHp();
        this.currentHp = master.getHp();
        this.maxArmor = master.getArmor();
        this.currentArmor = master.getArmor();

        this.baseAttack = master.getAttack();
        this.currentAttack = master.getAttack();

        this.baseSpeed = master.getSpeed();
        this.currentSpeed = master.getSpeed();

        this.skills = skills;
        this.imageUrl = master.getImageUrl();
        this.isPlayerSide = isPlayerSide;
    }

    // --- 状態判定 ---

    /** HPが1以上で生存（仕様書: 0以下で死亡判定） */
    public boolean isAlive() {
        return this.currentHp > 0;
    }

    /** 敵であり、かつHPがぴったり0の場合のみ仲間にできる */
    public boolean isTameable() {
        return !this.isPlayerSide && this.currentHp == 0;
    }

    // --- 戦闘アクション ---

    /**
     * ダメージ適用（仕様書のダメージ計算: アーマー → HP の順に減らす）
     * @return HPに通ったダメージ
     */
    public int applyDamage(int damage) {
        return applyDamage(damage, 1, false);
    }

    /**
     * ダメージ適用の本体
     * @param damage        与えるダメージ
     * @param armorFactor   アーマーへのダメージ効率（鎧砕きは2）
     * @param keepAtZero    trueなら、倒す場合でもHPをぴったり0で止める（みね打ち）
     * @return HPに通ったダメージ
     */
    public int applyDamage(int damage, int armorFactor, boolean keepAtZero) {
        int remaining = Math.max(0, damage);

        // 防御中はダメージ半減
        if (this.guarding) {
            remaining = remaining / 2;
        }

        // アーマーで吸収（armorFactor倍の効率で削る）
        if (this.currentArmor > 0 && remaining > 0) {
            int factor = Math.max(1, armorFactor);
            int armorDamage = remaining * factor;
            if (this.currentArmor >= armorDamage) {
                this.currentArmor -= armorDamage;
                remaining = 0;
            } else {
                // アーマーを削り切るのに使ったダメージ分を差し引く
                int usedDamage = (this.currentArmor + factor - 1) / factor;
                remaining -= usedDamage;
                this.currentArmor = 0;
            }
        }

        int before = this.currentHp;
        this.currentHp -= remaining;
        if (keepAtZero && before > 0 && this.currentHp < 0) {
            this.currentHp = 0;
        }
        return before - this.currentHp;
    }

    /**
     * 回復処理（最大HPを超えない）。死んでいる場合は回復しない。
     * @return 実際に回復した量
     */
    public int heal(int amount) {
        if (!isAlive()) return 0;
        int before = this.currentHp;
        this.currentHp = Math.min(this.maxHp, this.currentHp + Math.max(0, amount));
        return this.currentHp - before;
    }

    /**
     * 攻撃力・素早さの変化（倍率は%表記。100なら変化なし）
     * 変化は重ねがけでき、最後にかかってから3ターン後に元の値へ戻る。
     */
    public void applyStatus(int attackRate, int speedRate) {
        if (attackRate != 100) {
            this.currentAttack = clampStatus(this.currentAttack * attackRate / 100, this.baseAttack);
            this.attackChangeTurns = STATUS_CHANGE_TURNS;
        }
        if (speedRate != 100) {
            this.currentSpeed = clampStatus(this.currentSpeed * speedRate / 100, this.baseSpeed);
            this.speedChangeTurns = STATUS_CHANGE_TURNS;
        }
    }

    /** 重ねがけしても、元の値の MIN_STATUS_PERCENT%〜MAX_STATUS_PERCENT% の範囲に収める */
    private static int clampStatus(int value, int base) {
        int min = base * MIN_STATUS_PERCENT / 100;
        int max = Math.max(base * MAX_STATUS_PERCENT / 100, 1);
        return Math.max(min, Math.min(max, value));
    }

    /** アーマー加算（最大値を超えてもよい） */
    public void addArmor(int amount) {
        this.currentArmor = Math.max(0, this.currentArmor + amount);
    }

    /** アーマーをX倍にする */
    public void multiplyArmor(int multiplier) {
        this.currentArmor = Math.max(0, this.currentArmor * multiplier);
    }

    /** 全ての技の使用回数を回復する */
    public void recoverSkillUses() {
        if (this.skills != null) {
            this.skills.forEach(BattleSkill::recover);
        }
    }

    /**
     * ターン終了時の処理。ステータス変化の残りターンを減らし、0になったら元に戻す。
     * @return 何かのステータスが元に戻ったら true
     */
    public boolean tickStatusChanges() {
        boolean reverted = false;
        if (this.attackChangeTurns > 0 && --this.attackChangeTurns == 0) {
            this.currentAttack = this.baseAttack;
            reverted = true;
        }
        if (this.speedChangeTurns > 0 && --this.speedChangeTurns == 0) {
            this.currentSpeed = this.baseSpeed;
            reverted = true;
        }
        return reverted;
    }

    /**
     * 仲間の成長: 最大HPと攻撃力を percent % 上げる（最低でも1上がる）。HPも同じだけ増える。
     */
    public void grow(int percent) {
        int hpUp = Math.max(1, this.maxHp * percent / 100);
        int atkUp = Math.max(1, this.baseAttack * percent / 100);
        this.maxHp += hpUp;
        if (isAlive()) {
            this.currentHp += hpUp;
        }
        this.baseAttack += atkUp;
        this.currentAttack = this.baseAttack;
    }

    // --- リセット系 ---

    /**
     * 戦闘終了時のステータスリセット（仕様書: バフ・デバフ解除、アーマーをmaxArmorに、技の使用回数をリセット）。
     * HPは次の戦闘へ持ち越す。
     */
    public void cleanupAfterBattle() {
        this.currentArmor = this.maxArmor;
        this.currentAttack = this.baseAttack;
        this.currentSpeed = this.baseSpeed;
        this.attackChangeTurns = 0;
        this.speedChangeTurns = 0;
        this.guarding = false;
        recoverSkillUses();
    }

    /** 完全回復（仲間にした時・休憩層で使う）。死亡していても蘇生する。 */
    public void fullyRecover() {
        this.currentHp = this.maxHp;
        cleanupAfterBattle();
    }
}
