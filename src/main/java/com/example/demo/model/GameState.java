package com.example.demo.model;

import java.io.Serializable;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

import lombok.Data;

/**
 * プレイヤーの冒険全体の状態を管理するクラス。
 * @SessionScope により、ブラウザ（ユーザー）ごとに1つのインスタンスが自動生成・保持されます。
 */
@Component
@SessionScope
@Data
public class GameState implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 最終階層（ボス戦） */
    public static final int MAX_FLOOR = 9;

    /** 主人公（デバッグ勇者）のモンスターID */
    public static final int HERO_MONSTER_ID = 99;

    /** 主人公を含めたパーティの最大人数 */
    public static final int MAX_PARTY_SIZE = 4;

    // 現在の階層
    private int currentFloor = 1;
    // 主人公・仲間モンスターを保持するパーティ
    private BattleParty playerParty = new BattleParty();
    // 主人公の強化用ポイント（層をクリアするたびに増える）
    private int upgradePoints = 0;

    // 直前にクリアした層（層クリア画面の表示用）
    private int lastClearedFloor = 0;

    // 層クリア画面の次に開く画面（/battle か /rest）
    private String nextPage = "/battle";

    // 戦闘中のみ存在する戦闘状態
    private BattleContext currentBattleContext;

    // 休憩層での回復がまだ済んでいないか
    private boolean restPending = false;

    // ゲームクリア済みか
    private boolean cleared = false;

    /** 主人公（パーティの先頭）がいるか */
    public boolean hasHero() {
        return !this.playerParty.getParty().isEmpty();
    }

    /** パーティに空きがある場合のみ、新しい仲間を追加する */
    public boolean addMonsterIfPossible(BattleMonster newMonster) {
        if (this.playerParty.getParty().size() < MAX_PARTY_SIZE) {
            newMonster.setPlayerSide(true);
            this.playerParty.addParty(newMonster);
            return true;
        }
        return false;
    }

    /**
     * 指定したインデックスのモンスターと新しいモンスターを入れ替える
     * @return 入れ替わりで外れたモンスター。主人公(0番)や範囲外を指定した場合は null
     */
    public BattleMonster replaceMonster(int indexToRemove, BattleMonster newMonster) {
        if (indexToRemove <= 0 || indexToRemove >= this.playerParty.getParty().size()) {
            return null;
        }
        newMonster.setPlayerSide(true);
        return this.playerParty.getParty().set(indexToRemove, newMonster);
    }

    /** 次の階層へ進む */
    public void advanceFloor() {
        this.currentFloor++;
    }

    /** ゲームオーバー時やタイトルに戻った時のリセット処理 */
    public void reset() {
        this.currentFloor = 1;
        this.upgradePoints = 0;
        this.lastClearedFloor = 0;
        this.nextPage = "/battle";
        this.playerParty = new BattleParty();
        this.currentBattleContext = null;
        this.restPending = false;
        this.cleared = false;
    }
}
