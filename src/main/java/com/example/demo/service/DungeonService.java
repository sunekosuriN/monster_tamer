package com.example.demo.service;

import java.util.List;
import java.util.Random;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.example.demo.entity.EnemyParty;
import com.example.demo.model.GameState;
import com.example.demo.repository.EnemyPartyRepository;

/**
 * 階層の進行と、階層ごとの敵パーティ抽選を担当する。
 *
 * 仕様書の流れ:
 * 1〜4層 → 休憩(癒しの泉) → 5〜8層 → 休憩(癒しの泉) → 9層(ボス) → ゲームクリア
 */
@Service
public class DungeonService {

    /** この層をクリアした後に休憩層（癒しの泉）がある */
    private static final List<Integer> REST_AFTER_FLOORS = List.of(4, 8);

    @Autowired
    private EnemyPartyRepository enemyPartyRepository;

    private final Random random = new Random();

    public boolean isBossFloor(int floor) {
        return floor >= GameState.MAX_FLOOR;
    }

    public boolean hasRestAfter(int floor) {
        return REST_AFTER_FLOORS.contains(floor);
    }

    /**
     * 指定階層の敵パーティを重み(weight)付きで抽選する。
     * その階層のデータが無い場合は、データがある一番近い下の階層から選ぶ
     * （現在のDBには5〜8層の編成が無いため）。
     * @return 抽選された編成。DBに1件も無ければ null
     */
    public EnemyParty chooseEnemyParty(int floor) {
        for (int f = floor; f >= 1; f--) {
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
