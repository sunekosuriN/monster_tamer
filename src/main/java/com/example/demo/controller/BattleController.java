package com.example.demo.controller;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.model.BattleContext;
import com.example.demo.model.PlayerCommand;
import com.example.demo.service.BattleService;

/**
 * 戦闘画面のAPIコントローラー
 */
@RestController
@RequestMapping("/battle")
public class BattleController {

    @Autowired
    private BattleService battleService;

    /** 戦闘開始（戦闘中に再読み込みした場合は今の戦闘を返す） */
    @PostMapping("/start")
    public ResponseEntity<BattleContext> startBattle() {
        BattleContext context = battleService.startBattle();
        return context != null ? ResponseEntity.ok(context) : ResponseEntity.badRequest().build();
    }

    /** ターンの実行: 生きている味方全員の命令をまとめて受け取る */
    @PostMapping("/action")
    public ResponseEntity<BattleContext> executeAction(@RequestBody List<PlayerCommand> commands) {
        BattleContext context = battleService.processTurn(commands);
        return context != null ? ResponseEntity.ok(context) : ResponseEntity.badRequest().build();
    }

    /** 敵を仲間にする */
    @PostMapping("/recruit")
    public ResponseEntity<BattleContext> recruitEnemy(
            @RequestParam(value = "enemyIndex", required = false) Integer enemyIndex,
            @RequestParam(value = "swapIndex", required = false) Integer swapIndex) {
        BattleContext context = battleService.recruitEnemy(enemyIndex, swapIndex);
        return context != null ? ResponseEntity.ok(context) : ResponseEntity.badRequest().build();
    }

    /** 倒した敵の技を主人公が習得する */
    @PostMapping("/learn")
    public ResponseEntity<BattleContext> learnSkill(
            @RequestParam("skillId") int skillId,
            @RequestParam(value = "discardSkillId", required = false) Integer discardSkillId) {
        BattleContext context = battleService.learnSkill(skillId, discardSkillId);
        return context != null ? ResponseEntity.ok(context) : ResponseEntity.badRequest().build();
    }

    /** 戦闘終了: 次に開く画面のURLを返す */
    @PostMapping("/finish")
    public Map<String, String> finishBattle() {
        return Map.of("next", battleService.finishBattle());
    }
}
