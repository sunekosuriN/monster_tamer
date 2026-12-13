package com.example.demo.controller;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.example.demo.entity.SkillMaster;
import com.example.demo.model.GameState;
import com.example.demo.repository.SkillMasterRepository;
import com.example.demo.service.BattleService;

@Controller
public class GameController {

    /** 技選択画面で選べる技（みね打ち、鎧砕き、鼓舞、応急手当、秘薬） */
    public static final List<Integer> INITIAL_SKILL_IDS = List.of(911, 912, 913, 914, 915);

    @Autowired
    private GameState gameState;

    @Autowired
    private SkillMasterRepository skillRepository;

    @Autowired
    private BattleService battleService;

    // タイトル画面
    @GetMapping("/")
    public String index() {
        gameState.reset();
        return "index";
    }

    // 技選択画面
    @GetMapping("/skill_select")
    public String skillSelect(Model model) {
        List<SkillMaster> skillList = skillRepository.findAllById(INITIAL_SKILL_IDS);
        model.addAttribute("skillList", skillList);
        return "skill_select";
    }

    // 戦闘画面（主人公がいなければタイトルへ）
    @GetMapping("/battle")
    public String battle() {
        if (!gameState.hasHero()) return "redirect:/";
        return "battle";
    }

    // 休憩層（癒しの泉）
    @GetMapping("/rest")
    public String rest(Model model) {
        if (!gameState.hasHero()) return "redirect:/";
        boolean healed = battleService.restAtSpring();
        model.addAttribute("healed", healed);
        model.addAttribute("party", gameState.getPlayerParty().getParty());
        model.addAttribute("nextFloor", gameState.getCurrentFloor());
        return "rest";
    }

    @GetMapping("/game_over")
    public String gameOver(Model model) {
        model.addAttribute("floor", gameState.getCurrentFloor());
        return "game_over";
    }

    @GetMapping("/game_clear")
    public String gameClear(Model model) {
        if (!gameState.isCleared()) return "redirect:/";
        model.addAttribute("party", gameState.getPlayerParty().getParty());
        return "game_clear";
    }
}
