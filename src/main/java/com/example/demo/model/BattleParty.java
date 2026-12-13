package com.example.demo.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class BattleParty implements Serializable {

    private static final long serialVersionUID = 1L;

    private List<BattleMonster> party = new ArrayList<>();

    // パーティにモンスターを追加
    public void addParty(BattleMonster monster) {
        this.party.add(monster);
    }

    // 全員死亡しているか（空のパーティは全滅とみなさない）
    public boolean isAllDead() {
        if (party == null || party.isEmpty()) {
            return false;
        }
        return party.stream().noneMatch(BattleMonster::isAlive);
    }

    // 生きているメンバーのみ取得
    public List<BattleMonster> getLivingMembers() {
        return party.stream()
                .filter(BattleMonster::isAlive)
                .toList();
    }

    // 特定のIDのモンスターを探す
    public Optional<BattleMonster> getMonsterById(int id) {
        return party.stream()
                .filter(m -> m.getId() == id)
                .findFirst();
    }
}
