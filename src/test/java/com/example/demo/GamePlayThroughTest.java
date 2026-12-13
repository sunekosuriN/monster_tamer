package com.example.demo;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 仕様書の第一目標「デバッグ用主人公でタイトル〜ゲームクリアまで正常に動作する」を、
 * 画面とAPIを実際に呼んで確かめるテスト。
 */
@SpringBootTest(properties = { "game.hero.debug=true", "game.event.egg-chance=0" })
@AutoConfigureMockMvc
class GamePlayThroughTest {

    private static final int ATTACK = 901;
    private static final int MINE_UCHI = 911;
    private static final Pattern NEXT_LINK = Pattern.compile("class=\"next-btn\" href=\"(/[a-z_]+)\"");

    @Autowired
    private MockMvc mvc;

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void 通常攻撃だけでタイトルからゲームクリアまで進める() throws Exception {
        String end = playGame(false);
        assertTrue(end.equals("/game_clear"), "最後の画面: " + end);
    }

    @Test
    void みね打ちで仲間を増やし報酬を受け取りながら進める() throws Exception {
        String end = playGame(true);
        assertTrue(end.equals("/game_clear") || end.equals("/game_over"), "最後の画面: " + end);
    }

    /**
     * 1回分のゲームを最後まで遊ぶ
     * @param tame true なら主人公はみね打ちを使い、仲間にできる敵は必ず仲間にする
     * @return 最後にたどり着いた画面
     */
    private String playGame(boolean tame) throws Exception {
        MockHttpSession session = new MockHttpSession();

        mvc.perform(get("/").session(session)).andExpect(status().isOk());
        mvc.perform(get("/skill_select").session(session)).andExpect(status().isOk());
        String initOk = mvc.perform(post("/api/init-player").session(session)
                .contentType(MediaType.APPLICATION_JSON).content("[911, 913, 915]"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(Boolean.parseBoolean(initOk), "主人公を作れなかった");

        String next = "/battle";
        int floorsVisited = 0;
        while (next.equals("/battle") || next.equals("/rest") || next.equals("/floor_clear")) {
            if (++floorsVisited > 30) fail("階層が進まない");

            if (next.equals("/floor_clear")) {
                // 層クリア画面: 強化ポイントを1つ使い、次へのリンク先に進む
                mvc.perform(post("/floor_clear/upgrade").param("stat", "ATTACK").session(session));
                String clearPage = mvc.perform(get("/floor_clear").session(session)).andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString();
                Matcher m = NEXT_LINK.matcher(clearPage);
                assertTrue(m.find(), "層クリア画面に次へのリンクが無い");
                next = m.group(1);
                continue;
            }
            if (next.equals("/rest")) {
                mvc.perform(get("/rest").session(session)).andExpect(status().isOk());
            }
            String page = mvc.perform(get("/battle").session(session)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertTrue(!page.contains("??"), "戦闘画面に未定義のメッセージキーがある");
            JsonNode ctx = postJson("/battle/start", session, null);

            int turns = 0;
            while (!ctx.get("battleOver").asBoolean()) {
                if (++turns > 200) fail("戦闘が終わらない");
                ctx = postJson("/battle/action", session, commandsFor(ctx, tame));
            }

            if (ctx.get("victory").asBoolean()) {
                ctx = claimReward(ctx, session, tame);
            }
            next = postJson("/battle/finish", session, null).get("next").asString();
        }

        mvc.perform(get(next).session(session)).andExpect(status().isOk());
        return next;
    }

    private List<Map<String, Object>> commandsFor(JsonNode ctx, boolean tame) {
        int target = -1;
        JsonNode enemies = ctx.get("enemyParty").get("party");
        for (int i = 0; i < enemies.size(); i++) {
            if (enemies.get(i).get("alive").asBoolean()) { target = i; break; }
        }
        List<Map<String, Object>> commands = new ArrayList<>();
        JsonNode allies = ctx.get("playerParty").get("party");
        for (int i = 0; i < allies.size(); i++) {
            JsonNode ally = allies.get(i);
            if (!ally.get("alive").asBoolean()) continue;
            int skillId = ATTACK;
            if (tame && i == 0 && hasUsableSkill(ally, MINE_UCHI)) {
                skillId = MINE_UCHI;
            }
            commands.add(Map.of("actorIndex", i, "skillId", skillId, "targetIndex", target));
        }
        return commands;
    }

    private boolean hasUsableSkill(JsonNode monster, int skillId) {
        for (JsonNode s : monster.get("skills")) {
            if (s.get("skillMaster").get("id").asInt() == skillId) {
                return s.get("remainingUses").asInt() != 0;
            }
        }
        return false;
    }

    private JsonNode claimReward(JsonNode ctx, MockHttpSession session, boolean tame) throws Exception {
        if (ctx.get("tamed").asBoolean() && tame) {
            JsonNode enemies = ctx.get("enemyParty").get("party");
            for (int i = 0; i < enemies.size(); i++) {
                if (enemies.get(i).get("tameable").asBoolean()) {
                    ctx = postJson("/battle/recruit?enemyIndex=" + i, session, null);
                    if (ctx.get("partyFull").asBoolean()) {
                        ctx = postJson("/battle/recruit?enemyIndex=" + i + "&swapIndex=1", session, null);
                    }
                    assertTrue(ctx.get("rewardClaimed").asBoolean(), "仲間にできなかった");
                    break;
                }
            }
        } else if (ctx.get("rewardSkills").size() > 0) {
            int skillId = ctx.get("rewardSkills").get(0).get("id").asInt();
            ctx = postJson("/battle/learn?skillId=" + skillId, session, null);
            if (!ctx.get("rewardClaimed").asBoolean()) {
                // 技が上限なので、通常攻撃・防御以外で最初に覚えている技を忘れる
                int discard = -1;
                for (JsonNode s : ctx.get("playerParty").get("party").get(0).get("skills")) {
                    int id = s.get("skillMaster").get("id").asInt();
                    if (id != ATTACK && id != 902) { discard = id; break; }
                }
                ctx = postJson("/battle/learn?skillId=" + skillId + "&discardSkillId=" + discard, session, null);
            }
            assertTrue(ctx.get("rewardClaimed").asBoolean(), "技を覚えられなかった");
        }
        return ctx;
    }

    private JsonNode postJson(String url, MockHttpSession session, Object body) throws Exception {
        var request = post(url).session(session);
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        MvcResult result = mvc.perform(request).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }
}
