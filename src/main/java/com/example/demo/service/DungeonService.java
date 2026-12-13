package com.example.demo.service;

import java.util.List;
import java.util.Random;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.demo.entity.EnemyParty;
import com.example.demo.model.GameState;
import com.example.demo.repository.EnemyPartyRepository;

/**
 * 階層の進行と、階層ごとの敵パーティ抽選を担当する。
 *
 * 仕様書の流れ:
 * 1〜4層 → 休憩(癒しの泉) → 5〜8層 → 休憩(癒しの泉) → 9層(ボス) → ゲームクリア
 *
 * 仕様書「2ステージ進むごとにパワーアップしたモンスターが出現する」に合わせ、
 * enemy_parties.floor の値を「段階」として読む（1〜2層→段階1、3〜4層→段階2、5〜6層→段階3、7〜8層→段階4）。
 * ボス層(9層)だけは enemy_parties.floor=9 の編成をそのまま使う。
 * game.dungeon.floors-per-stage=1 にすると、enemy_parties.floor を層の番号としてそのまま使う。
 */
@Service
public class DungeonService {

    /** この層をクリアした後に休憩層（癒しの泉）がある */
    private static final List<Integer> REST_AFTER_FLOORS = List.of(4, 8);

    @Autowired
    private EnemyPartyRepository enemyPartyRepository;

    /** 何層ごとに敵が強くなるか */
    @Value("${game.dungeon.floors-per-stage:2}")
    private int floorsPerStage = 2;

    /** 層の名前（仕様書のゲームの流れ） */
    private static final String[] AREA_NAMES = {
            "はじまりの草原", "はじまりの草原",
            "不気味な森", "不気味な森",
            "魔王城入り口", "魔王城入り口",
            "ドラゴンの間", "ドラゴンの間",
            "祭壇"
    };

    private final Random random = new Random();

    /** 層の名前 */
    public String areaName(int floor) {
        if (floor < 1) return AREA_NAMES[0];
        return AREA_NAMES[Math.min(floor, AREA_NAMES.length) - 1];
    }

    /** 敵編成を探す時に使う enemy_parties.floor の値 */
    public int enemyDataFloor(int floor) {
        if (isBossFloor(floor)) return floor;
        int perStage = Math.max(1, floorsPerStage);
        return (floor + perStage - 1) / perStage;
    }

    public boolean isBossFloor(int floor) {
        return floor >= GameState.MAX_FLOOR;
    }

    public boolean hasRestAfter(int floor) {
        return REST_AFTER_FLOORS.contains(floor);
    }

    /**
     * 指定階層の敵パーティを重み(weight)付きで抽選する。
     * その段階のデータが無い場合は、データがある一番近い下の段階から選ぶ。
     * @return 抽選された編成。DBに1件も無ければ null
     */
    public EnemyParty chooseEnemyParty(int floor) {
        for (int f = enemyDataFloor(floor); f >= 1; f--) {
            List<EnemyParty> candidates = enemyPartyRepository.findByFloor(f);
            if (!candidates.isEmpty()) {
                return pickWeighted(candidates);
            }
        }
        return null;
    }

    private EnemyParty pickWeighted(List<EnemyParty> candidates) {
        int total = candidates.stream().mapToInt(p -> Math.max(1, p.getWeight())).sum();
        int roll = random.nextInt(total);
        for (EnemyParty party : candidates) {
            roll -= Math.max(1, party.getWeight());
            if (roll < 0) {
                return party;
            }
        }
        return candidates.get(candidates.size() - 1);
    }
}
