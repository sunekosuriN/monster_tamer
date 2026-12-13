/**
 * 魔物使いのダンジョン - 戦闘メインロジック (battle.js)
 *
 * 1ターンの流れ（仕様書）:
 *   生きている味方1体ずつ「命令 → 対象選択」 → 全員分そろったらサーバーへ送信
 *   → サーバーが敵の行動と素早さ順の処理を行い、結果のログを返す → メッセージを順に表示
 */

const SKILL_ID_ATTACK = 901;
const SKILL_ID_DEFENSE = 902;
const SKILL_ID_MINE_UCHI = 911;
const MAX_HERO_SKILLS = 5;

// --- 状態 ---
let currentContext = null;      // サーバーから受け取った戦闘データ
let phase = "loading";          // loading | command | waiting | messages | result
let commands = {};              // 味方の位置 → { actorIndex, skillId, targetIndex }
let selectedAllyIndex = null;   // 命令を入力中の味方
let targeting = null;           // 対象選択中: { side: "enemy"|"ally", skillId, wantDead }

// メッセージ送り用
let messageQueue = [];
let afterMessages = null;

// リザルト用
let pendingRecruitEnemyIndex = null;
let pendingLearnSkillId = null;

document.addEventListener("DOMContentLoaded", () => {
    startBattle();
});

/* =========================================
   サーバー通信
   ========================================= */

async function postJson(url, body) {
    const options = { method: "POST" };
    if (body !== undefined) {
        options.headers = { "Content-Type": "application/json" };
        options.body = JSON.stringify(body);
    }
    const response = await fetch(url, options);
    if (!response.ok) throw new Error(`${url}: ${response.status}`);
    return response.json();
}

async function startBattle() {
    try {
        currentContext = await postJson("/battle/start");
        renderStaticParts();
        if (currentContext.battleOver) {
            // 戦闘終了後に再読み込みした場合はリザルトから
            showResultModal();
        } else {
            showMessages(currentContext.logs, beginCommandPhase);
        }
    } catch (e) {
        console.error(e);
        setMessage("Error: 戦闘を開始できませんでした。タイトルからやり直してください。");
    }
}

async function submitTurn() {
    phase = "waiting";
    hideOverlay();
    setMessage("……");
    try {
        currentContext = await postJson("/battle/action", Object.values(commands));
        renderStaticParts();
        showMessages(currentContext.logs, () => {
            if (currentContext.battleOver) {
                showResultModal();
            } else {
                beginCommandPhase();
            }
        });
    } catch (e) {
        console.error("Action Error:", e);
        setMessage("Error: 行動を送信できませんでした。");
    }
}

/* =========================================
   描画
   ========================================= */

function renderStaticParts() {
    if (!currentContext) return;
    updateBackground();
    updateFloorBanner();
    renderUnits();
}

/** 画面左上に「3層 不気味な森」のように表示する */
function updateFloorBanner() {
    const banner = document.getElementById("floor-banner");
    if (!banner) return;
    const floor = currentContext.currentFloor || 1;
    const boss = currentContext.bossBattle ? "　BOSS" : "";
    banner.innerText = `${floor}層　${currentContext.areaName || ""}${boss}`;
}

/**
 * ダメージの目安（サーバーの計算式と同じ。防御中の相手には半分になる）
 * @return ダメージを与えない技は 0
 */
function estimateDamage(unit, master) {
    const atk = unit.currentAttack || 0;
    const value = master.damageValue || 0;
    const mult = Math.max(1, master.damageMultiplier || 0);
    switch (master.effectType) {
        case "BASIC_ATTACK": return atk * mult;
        case "ATK":
        case "ATK_HEAL":
        case "ATK_ARMOR": return atk + value;
        case "ATK_MULTI": return (atk + value) * mult;
        case "ATK_RATIO_SPD": return atk + (unit.currentSpeed || 0) * mult;
        case "ATK_RATIO_ARMOR": return atk + (unit.currentArmor || 0) * mult;
        case "SUICIDE_ATTACK": return (Math.max(0, unit.currentHp) + (unit.currentArmor || 0)) * mult;
        default: return 0;
    }
}

/** 技の説明に添える一言（ダメージ目安など） */
function damageHint(unit, master) {
    const dmg = estimateDamage(unit, master);
    if (dmg <= 0) return "";
    let hint = `ダメージ目安 ${dmg}`;
    if (master.effectType === "ATK_MULTI") hint += `（${dmg / Math.max(1, master.damageMultiplier)}×${master.damageMultiplier}回）`;
    if (master.effectType === "ATK_ARMOR") hint += "（アーマーには2倍）";
    if (master.id === SKILL_ID_MINE_UCHI) hint += "（HPを0で止める）";
    return hint;
}

/** 背景切り替え (2層ごとに1枚) */
function updateBackground() {
    const screen = document.getElementById("battle-screen");
    const floor = currentContext.currentFloor || 1;
    const bgNum = Math.min(5, Math.ceil(floor / 2));
    screen.style.backgroundImage = `url('/images/floor/floor${bgNum}.png')`;
    screen.style.backgroundSize = "cover";
}

function renderUnits() {
    const enemyArea = document.getElementById("enemy-area");
    enemyArea.innerHTML = "";
    currentContext.enemyParty.party.forEach((unit, index) => {
        const box = createUnitBox(unit, true);
        if (targeting && targeting.side === "enemy" && unit.alive) {
            box.classList.add("targetable");
            box.onclick = () => chooseTarget(index);
        }
        enemyArea.appendChild(box);
    });

    const allyArea = document.getElementById("ally-area");
    allyArea.innerHTML = "";
    currentContext.playerParty.party.forEach((unit, index) => {
        const box = createUnitBox(unit, false);

        if (targeting && targeting.side === "ally" && unit.alive !== targeting.wantDead) {
            box.classList.add("targetable");
            box.onclick = () => chooseTarget(index);
        } else if (phase === "command" && !targeting && unit.alive) {
            // 命令済みの味方を選び直すこともできる
            box.onclick = () => selectAlly(index);
        }

        if (phase === "command" && selectedAllyIndex === index) {
            box.classList.add("selected-unit");
        }
        const badge = document.createElement("div");
        badge.className = "command-badge";
        badge.textContent = (phase === "command" && commands[index]) ? `✔ ${skillName(unit, commands[index].skillId)}` : "";
        box.appendChild(badge);

        allyArea.appendChild(box);
    });
}

function createUnitBox(unit, isEnemy) {
    const div = document.createElement("div");
    div.className = `unit-box ${isEnemy ? "enemy" : "ally"} ${unit.alive ? "" : "dead"}`;

    const hideHp = isEnemy && currentContext.bossBattle;   // ボスはHPを表示しない（仕様書）
    const hp = Math.max(0, unit.currentHp);
    const hpPercent = clampPercent(hp / Math.max(1, unit.maxHp) * 100);
    const hasArmor = unit.maxArmor > 0 || unit.currentArmor > 0;
    const armorPercent = clampPercent(unit.currentArmor / Math.max(1, unit.maxArmor) * 100);
    const imgUrl = unit.imageUrl || "/images/monsters/bomb.png";
    const hpText = hideHp ? "???" : `${hp} / ${unit.maxHp}`;
    const guard = unit.guarding ? " 🛡️防御中" : "";

    div.innerHTML = `
        <div class="unit-name">${escapeHtml(unit.name)}</div>
        <div class="img-container">
            <img src="${escapeHtml(imgUrl)}" class="unit-img" onerror="this.onerror=null;this.src='/images/monsters/bomb.png';">
        </div>
        <div class="armor-bar-container" style="${hasArmor ? "" : "display:none;"}">
            <div class="armor-bar-fill" style="width: ${armorPercent}%"></div>
        </div>
        <div class="hp-bar-container" style="${hideHp ? "display:none;" : ""}">
            <div class="hp-bar-fill" style="width: ${hpPercent}%"></div>
        </div>
        <div class="hp-text">
            ${hpText}${hasArmor ? ` <span class="armor-text">(🛡️${unit.currentArmor})</span>` : ""}${guard}
        </div>
    `;
    return div;
}

function hideOverlay() {
    document.getElementById("action-overlay").classList.add("hidden");
}

function renderOverlay() {
    const overlay = document.getElementById("action-overlay");
    if (phase !== "command" || selectedAllyIndex === null) {
        overlay.classList.add("hidden");
        return;
    }
    overlay.classList.remove("hidden");
    document.getElementById("command-panel").classList.toggle("hidden", !!targeting);
    document.getElementById("cancel-panel").classList.toggle("hidden", !targeting);
}

/* =========================================
   メッセージ送り
   ========================================= */

function setMessage(text) {
    document.getElementById("log-message-area").innerText = text;
    document.getElementById("message-next-indicator").classList.add("hidden");
}

/** ログを1件ずつクリックで送り、全部表示したら onDone を呼ぶ */
function showMessages(logs, onDone) {
    afterMessages = onDone;
    messageQueue = [...(logs || [])];
    if (messageQueue.length === 0) {
        finishMessages();
        return;
    }
    phase = "messages";
    hideOverlay();
    renderUnits();
    showNextMessage();
}

function onMessageClick() {
    if (phase === "messages") {
        showNextMessage();
    }
}

function showNextMessage() {
    if (messageQueue.length === 0) {
        finishMessages();
        return;
    }
    document.getElementById("log-message-area").innerText = messageQueue.shift();
    document.getElementById("message-next-indicator").classList.remove("hidden");
}

function finishMessages() {
    document.getElementById("message-next-indicator").classList.add("hidden");
    const next = afterMessages;
    afterMessages = null;
    if (next) next();
}

/* =========================================
   命令入力
   ========================================= */

function beginCommandPhase() {
    phase = "command";
    commands = {};
    targeting = null;
    selectedAllyIndex = null;
    selectNextAlly();
}

/** まだ命令していない、生きている味方を順に選ぶ。全員そろったら送信 */
function selectNextAlly() {
    const party = currentContext.playerParty.party;
    const next = party.findIndex((u, i) => u.alive && !commands[i]);
    if (next === -1) {
        submitTurn();
        return;
    }
    selectAlly(next);
}

function selectAlly(index) {
    selectedAllyIndex = index;
    targeting = null;
    const actor = currentContext.playerParty.party[index];
    setMessage(`${actor.name} はどうする？`);
    renderUnits();
    renderOverlay();
}

function currentActor() {
    return currentContext.playerParty.party[selectedAllyIndex];
}

function findSkill(unit, skillId) {
    return (unit.skills || []).find(s => s.skillMaster.id === skillId);
}

function skillName(unit, skillId) {
    const s = findSkill(unit, skillId);
    return s ? s.skillMaster.name : "";
}

function setCommand(skillId, targetIndex) {
    commands[selectedAllyIndex] = { actorIndex: selectedAllyIndex, skillId, targetIndex };
    targeting = null;
    selectNextAlly();
}

function commandAttack() {
    if (phase !== "command") return;
    const skill = findSkill(currentActor(), SKILL_ID_ATTACK);
    startTargeting(skill ? skill.skillMaster : { id: SKILL_ID_ATTACK, targetType: "ENEMY" });
}

function commandDefend() {
    if (phase !== "command") return;
    setCommand(SKILL_ID_DEFENSE, selectedAllyIndex);
}

function openSkillWindow() {
    if (phase !== "command" || selectedAllyIndex === null) return;

    const skillList = document.getElementById("skill-list");
    skillList.innerHTML = "";
    const actor = currentActor();
    document.getElementById("skill-window-title").innerText = `${actor.name} の技`;

    const skills = (actor.skills || []).filter(s =>
        s.skillMaster.id !== SKILL_ID_ATTACK && s.skillMaster.id !== SKILL_ID_DEFENSE);

    if (skills.length === 0) {
        skillList.innerHTML = "<p>使える技がありません</p>";
    }
    skills.forEach(skill => {
        const master = skill.skillMaster;
        const btn = document.createElement("button");
        btn.className = "skill-btn";
        const usable = master.maxUses === -1 || skill.remainingUses > 0;
        const uses = master.maxUses === -1 ? "∞" : `${skill.remainingUses}/${master.maxUses}`;
        const hint = damageHint(actor, master);
        btn.innerHTML = `<div class="s-name">${escapeHtml(master.name)}</div>`
            + `<div class="s-uses">回数: ${uses}</div>`
            + `<div class="s-desc">${escapeHtml(master.description || "")}</div>`
            + (hint ? `<div class="s-hint">${escapeHtml(hint)}</div>` : "");
        if (usable) {
            btn.onclick = () => {
                closeSkillWindow();
                startTargeting(master);
            };
        } else {
            btn.disabled = true;
            btn.style.opacity = "0.5";
        }
        skillList.appendChild(btn);
    });
    document.getElementById("skill-window").classList.remove("hidden");
}

function closeSkillWindow() {
    document.getElementById("skill-window").classList.add("hidden");
}

/** 技の対象タイプに応じて、対象選択に入るか、そのまま命令を確定する */
function startTargeting(master) {
    const type = master.targetType || "ENEMY";
    if (type === "SELF") {
        setCommand(master.id, selectedAllyIndex);
        return;
    }
    if (type === "ENEMY_ALL" || type === "ALLY_ALL") {
        setCommand(master.id, null);
        return;
    }
    if (type === "ALLY" || type === "ALLY_SINGLE" || type === "ALLY_DEAD") {
        targeting = { side: "ally", skillId: master.id, wantDead: type === "ALLY_DEAD" };
        setMessage("対象の【味方】を選んでください");
    } else {
        const living = currentContext.enemyParty.party
            .map((u, i) => (u.alive ? i : -1)).filter(i => i >= 0);
        if (living.length === 1) {
            // 敵が1体なら選ぶまでもない
            setCommand(master.id, living[0]);
            return;
        }
        targeting = { side: "enemy", skillId: master.id, wantDead: false };
        const hint = damageHint(currentActor(), master);
        setMessage("対象の【敵】を選んでください" + (hint ? `　${hint}` : ""));
    }
    renderUnits();
    renderOverlay();
}

function chooseTarget(index) {
    if (!targeting) return;
    setCommand(targeting.skillId, index);
}

function cancelTargeting() {
    if (selectedAllyIndex === null) return;
    selectAlly(selectedAllyIndex);
}

function openStatusWindow() {
    if (selectedAllyIndex === null) return;
    const unit = currentActor();
    alert(`【ステータス】\n${unit.name}\nHP: ${Math.max(0, unit.currentHp)}/${unit.maxHp}\n攻撃力: ${unit.currentAttack}\n素早さ: ${unit.currentSpeed}\nアーマー: ${unit.currentArmor}/${unit.maxArmor}`);
}

/* =========================================
   リザルト（報酬・次の階層へ）
   ========================================= */

function showResultModal() {
    phase = "result";
    hideOverlay();
    renderUnits();

    const modal = document.getElementById("result-modal");
    modal.classList.remove("hidden");
    const title = document.getElementById("result-title");
    const body = document.getElementById("result-body");
    const guide = document.getElementById("result-guide");
    const list = document.getElementById("result-list");
    const buttons = document.getElementById("result-buttons");
    list.innerHTML = "";
    buttons.innerHTML = "";
    guide.innerText = "";

    if (!currentContext.victory) {
        title.innerText = "DEFEAT...";
        title.style.color = "#ff4757";
        body.innerText = "味方が全滅してしまった...";
        buttons.appendChild(makeButton("次へ", finishBattle));
        return;
    }

    title.innerText = "VICTORY!!";
    title.style.color = "#f1c40f";
    body.innerText = (currentContext.rewardClaimed && currentContext.logs && currentContext.logs.length)
        ? currentContext.logs.join("\n")
        : "敵を全滅させた！";

    if (currentContext.rewardClaimed) {
        buttons.appendChild(makeButton("次へ", finishBattle));
    } else if (currentContext.tamed) {
        renderRecruitChoices(guide, list, buttons);
    } else if (currentContext.rewardSkills && currentContext.rewardSkills.length > 0) {
        renderLearnChoices(guide, list, buttons);
    } else {
        buttons.appendChild(makeButton("次へ", finishBattle));
    }
}

/** 仲間にする敵を選ぶ。満員なら外す味方を選ぶ */
function renderRecruitChoices(guide, list, buttons) {
    const party = currentContext.playerParty.party;

    if (currentContext.partyFull && pendingRecruitEnemyIndex !== null) {
        guide.innerText = "パーティがいっぱいです。別れるモンスターを選んでください（主人公は外せません）";
        party.forEach((unit, index) => {
            if (index === 0) return;
            list.appendChild(makeButton(`${unit.name} と別れる`, () => recruitEnemy(pendingRecruitEnemyIndex, index)));
        });
        buttons.appendChild(makeButton("仲間にしない", finishBattle));
        return;
    }

    guide.innerText = "仲間にするモンスターを選んでください";
    currentContext.enemyParty.party.forEach((unit, index) => {
        if (!unit.tameable) return;
        list.appendChild(makeButton(`${unit.name} を仲間にする`, () => recruitEnemy(index, null)));
    });
    buttons.appendChild(makeButton("断る", finishBattle));
}

/** 倒した敵の技から1つ習得する。上限なら忘れる技を選ぶ */
function renderLearnChoices(guide, list, buttons) {
    const hero = currentContext.playerParty.party[0];
    const learned = hero.skills.filter(s =>
        s.skillMaster.id !== SKILL_ID_ATTACK && s.skillMaster.id !== SKILL_ID_DEFENSE);

    if (pendingLearnSkillId !== null && learned.length >= MAX_HERO_SKILLS) {
        guide.innerText = `覚えられる技は${MAX_HERO_SKILLS}つまでです。忘れる技を選んでください`;
        learned.forEach(s => {
            list.appendChild(makeButton(`${s.skillMaster.name} を忘れる`, () => learnSkill(pendingLearnSkillId, s.skillMaster.id)));
        });
        buttons.appendChild(makeButton("覚えない", finishBattle));
        return;
    }

    guide.innerText = `${hero.name} が覚える技を1つ選んでください`;
    currentContext.rewardSkills.forEach(skill => {
        const label = `${skill.name}：${skill.description || ""}`;
        list.appendChild(makeButton(label, () => {
            if (learned.length >= MAX_HERO_SKILLS) {
                pendingLearnSkillId = skill.id;
                showResultModal();
            } else {
                learnSkill(skill.id, null);
            }
        }));
    });
    buttons.appendChild(makeButton("覚えない", finishBattle));
}

async function recruitEnemy(enemyIndex, swapIndex) {
    try {
        pendingRecruitEnemyIndex = enemyIndex;
        const params = new URLSearchParams({ enemyIndex });
        if (swapIndex !== null && swapIndex !== undefined) params.append("swapIndex", swapIndex);
        currentContext = await postJson(`/battle/recruit?${params}`);
        showResultModal();
    } catch (e) { console.error(e); }
}

async function learnSkill(skillId, discardSkillId) {
    try {
        const params = new URLSearchParams({ skillId });
        if (discardSkillId !== null && discardSkillId !== undefined) params.append("discardSkillId", discardSkillId);
        currentContext = await postJson(`/battle/learn?${params}`);
        pendingLearnSkillId = null;
        showResultModal();
    } catch (e) { console.error(e); }
}

async function finishBattle() {
    try {
        const result = await postJson("/battle/finish");
        location.href = result.next || "/";
    } catch (e) { console.error(e); }
}

/* =========================================
   小物
   ========================================= */

function makeButton(label, onClick) {
    const btn = document.createElement("button");
    btn.className = "cmd-btn";
    btn.innerText = label;
    btn.onclick = onClick;
    return btn;
}

function clampPercent(value) {
    if (!isFinite(value)) return 0;
    return Math.max(0, Math.min(100, value));
}

function escapeHtml(text) {
    return String(text ?? "")
        .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
}
