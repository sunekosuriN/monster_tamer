package com.example.demo.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import com.example.demo.entity.SkillMaster;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class BattleContext implements Serializable {

    private static final long serialVersionUID = 1L;

    private BattleParty playerParty = new BattleParty();
    private BattleParty enemyParty = new BattleParty();

    private int currentFloor = 1;
    private int turnCount = 1;

    // JavaScriptの currentContext.logs と名前を一致させる
    private List<String> logs = new ArrayList<>();

    private boolean isBattleOver = false;
    private boolean isVictory = false;

    // 仲間にできる敵がいるか（報酬：仲間）
    private boolean isTamed = false;

    // 報酬を受け取った（または辞退した）か
    private boolean rewardClaimed = false;

    // 仲間にしようとしたがパーティが満員だった（入れ替え先を選ぶ必要がある）
    private boolean partyFull = false;

    // 報酬として主人公が習得できる技（仲間にできる敵がいない場合）
    private List<SkillMaster> rewardSkills = new ArrayList<>();

    // ボス戦かどうか（ボスはHPを表示しない）
    private boolean bossBattle = false;

    // 層の名前（はじまりの草原 など）
    private String areaName = "";

    // ボス層手前の卵イベント中か（卵を壊すと黒龍が現れる）
    private boolean eggEvent = false;

    public void addLog(String message) {
        if (message != null && !message.isEmpty()) {
            this.logs.add(message);
        }
    }

    /** ターン開始時に古いログを消去する（フロントには「そのターンに起きたこと」だけを送る） */
    public void clearLogs() {
        this.logs.clear();
    }
}
