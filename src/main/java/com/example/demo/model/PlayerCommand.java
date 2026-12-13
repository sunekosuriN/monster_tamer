package com.example.demo.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 味方1体ぶんの命令（どの味方が、どの技を、誰に使うか）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PlayerCommand {
    private int actorIndex;
    private int skillId;
    private Integer targetIndex;
}
