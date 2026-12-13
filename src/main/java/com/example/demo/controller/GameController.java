package com.example.demo.controller;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.example.demo.entity.SkillMaster;
import com.example.demo.model.GameState;
import com.example.demo.repository.SkillMasterRepository;
import com.example.demo.service.BattleService;
import com.example.demo.service.DungeonService;
import com.example.demo.service.HeroService;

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

    @Autowired
    private HeroService heroService;

    @Autowired
    private DungeonService dungeonService;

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

    // 層クリア画面: 強化ポイントで主人公を強化してから次へ進む
    @GetMapping("/floor_clear")
    public String floorClear(Model model) {
        if (!gameState.hasHero()) return "redirect:/";
        if (gameState.getCurrentBattleContext() != null || gameState.getLastClearedFloor() == 0) {
            return "redirect:/battle";
        }
        String next = gameState.getNextPage();
        model.addAttribute("clearedFloor", gameState.getLastClearedFloor());
        model.addAttribute("areaName", dungeonService.areaName(gameState.getLastClearedFloor()));
        model.addAttribute("points", gameState.getUpgradePoints());
        model.addAttribute("hero", gameState.getPlayerParty().getParty().get(0));
        model.addAttribute("allies", gameState.getPlayerParty().getParty().subList(1, gameState.getPlayerParty().getParty().size()));
        model.addAttribute("allyGrowth", heroService.getAllyGrowthPercent());
        model.addAttribute("stats", HeroService.Stat.values());
        model.addAttribute("heroService", heroService);
        model.addAttribute("nextPage", next);
        model.addAttribute("nextLabel", "/rest".equals(next) ? "癒しの泉へ進む" : gameState.getCurrentFloor() + "層へ進む");
        return "floor_clear";
    }

    // 強化ポイントを1つ使う
    @PostMapping("/floor_clear/upgrade")
    public String upgrade(@RequestParam("stat") String stat) {
        if (gameState.getCurrentBattleContext() == null) {
            HeroService.Stat target = null;
            for (HeroService.Stat s : HeroService.Stat.values()) {
                if (s.name().equals(stat)) target = s;
            }
            heroService.upgrade(gameState, target);
        }
        return "redirect:/floor_clear";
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
