-- =============================================================================
-- バランス調整（モンスター・技・敵編成の数値）
--
-- アプリ起動時に毎回実行される（application.properties の spring.sql.init.*）。
-- UPDATE文だけなので、何度実行しても同じ結果になる。
-- 元のDBの数値に戻したい場合は spring.sql.init.mode=never にして、DBを入れ直す。
--
-- 方針
--  * 敵は2層ごとに強くなる（enemy_parties.floor を「段階」として読む）。
--    段階1=1〜2層、段階2=3〜4層、段階3=5〜6層、段階4=7〜8層、9=ボス
--  * 仲間にしたモンスターが次の段階でも少し役に立つよう、段階ごとの差をなだらかにした
--  * 1撃で味方が倒れるほどの大技は控えめにし、ボスの初手は「防御」で耐えられるようにした
--  * 黒龍は通常の編成から外し、ボス層手前の卵イベント（卵を壊すと出現）でだけ出る
-- 数値は自動プレイのシミュレーション（BalanceSimulationTest）で確かめて決めた。
-- =============================================================================

-- ---------- モンスター（HP / アーマー / 攻撃力 / 素早さ） ----------
-- はじまりの草原（1〜2層）
UPDATE monsters_master SET hp = 30, armor = 30, attack = 5, speed = 60 WHERE id = 1; -- ラッキー（元: 10/800/1/100）
UPDATE monsters_master SET hp = 30, armor = 30, attack = 5, speed = 60 WHERE id = 2; -- ハッピー（元: 10/800/1/100）
UPDATE monsters_master SET hp = 25, armor = 5, attack = 5, speed = 5 WHERE id = 3; -- 森本君（元: 10/5/1/5）
UPDATE monsters_master SET hp = 35, armor = 5, attack = 8, speed = 25 WHERE id = 4; -- マジックキャット（元: 10/5/5/5）
UPDATE monsters_master SET hp = 50, armor = 10, attack = 12, speed = 8 WHERE id = 5; -- オーガ（元: 10/10/10/5）
UPDATE monsters_master SET hp = 45, armor = 10, attack = 10, speed = 10 WHERE id = 6; -- ビッグヘッド（元: 10/10/10/5）
UPDATE monsters_master SET hp = 35, armor = 5, attack = 8, speed = 30 WHERE id = 7; -- ブリッツェン（元: 10/5/5/5）
-- 不気味な森（3〜4層）
UPDATE monsters_master SET hp = 150, armor = 15, attack = 17, speed = 15 WHERE id = 8; -- ハナ・サキ（元: 100/20/20/5）
UPDATE monsters_master SET hp = 130, armor = 15, attack = 17, speed = 18 WHERE id = 9; -- アトラク・ナクア（元: 100/20/20/5）
UPDATE monsters_master SET hp = 150, armor = 25, attack = 21, speed = 12 WHERE id = 10; -- ハイ・スケルトン（元: 100/20/20/5）
UPDATE monsters_master SET hp = 140, armor = 15, attack = 17, speed = 20 WHERE id = 11; -- ブラックウィッチ（元: 100/15/15/5）
UPDATE monsters_master SET hp = 150, armor = 20, attack = 21, speed = 25 WHERE id = 12; -- シャドウウルフ（元: 100/20/20/5）
-- 魔王城入り口（5〜6層）
UPDATE monsters_master SET hp = 420, armor = 50, attack = 28, speed = 10 WHERE id = 13; -- 人面樹（元: 500/50/25/5）
UPDATE monsters_master SET hp = 400, armor = 40, attack = 26, speed = 15 WHERE id = 14; -- ホーリースライム（元: 500/50/25/5）
UPDATE monsters_master SET hp = 400, armor = 80, attack = 30, speed = 12 WHERE id = 15; -- アーマードスケルトン（元: 500/100/30/5）
-- ドラゴンの間（7〜8層）
UPDATE monsters_master SET hp = 450, armor = 80, attack = 35, speed = 25 WHERE id = 16; -- ワイバーン（元: 1000/150/50/5）
UPDATE monsters_master SET hp = 500, armor = 100, attack = 38, speed = 20 WHERE id = 17; -- レッドドラゴン（元: 1000/150/50/5）
UPDATE monsters_master SET hp = 450, armor = 80, attack = 35, speed = 10 WHERE id = 18; -- アースドレイク（元: 1000/150/50/5）
UPDATE monsters_master SET hp = 450, armor = 80, attack = 35, speed = 18 WHERE id = 19; -- アジュールドラゴン（元: 1000/150/50/5）
-- 卵イベントの黒龍・ボス
UPDATE monsters_master SET hp = 1500, armor = 200, attack = 60, speed = 20 WHERE id = 21; -- 黒龍ニーズヘッグ（元: 5000/500/100/5）
UPDATE monsters_master SET hp = 1400, armor = 200, attack = 40, speed = 15 WHERE id = 22; -- クトゥルー（元: 8000/1000/100/5）

-- ---------- 技 ----------
UPDATE skills_master SET damage_value = 10, description = '敵に10ダメージを与える' WHERE id = 7; -- 体当たり
UPDATE skills_master SET damage_multiplier = 2, description = 'HP+アーマーの2倍ダメを与え自身は死亡する' WHERE id = 9; -- 大爆発
UPDATE skills_master SET damage_value = 20, description = '敵に20ダメージを与える' WHERE id = 13; -- 重い一撃
UPDATE skills_master SET damage_value = 10, description = '敵全体に10ダメージを与える' WHERE id = 15; -- 棍棒振り回し
UPDATE skills_master SET damage_value = 15, description = '敵に15ダメージを与える' WHERE id = 17; -- ヘッドバット
UPDATE skills_master SET damage_value = 15, description = '敵に15ダメージを与える' WHERE id = 21; -- 角突き
UPDATE skills_master SET damage_value = 20, description = '20ダメを与え自身のHPを回復する' WHERE id = 23; -- 吸い取り
UPDATE skills_master SET damage_value = 40, description = '自身のHPを40回復する' WHERE id = 24; -- 光合成
UPDATE skills_master SET damage_value = 25, description = '敵に25ダメージを与える' WHERE id = 26; -- 猛毒の牙
UPDATE skills_master SET change_armor = 30, description = '自身のアーマーを30追加する' WHERE id = 27; -- 巣を張る
UPDATE skills_master SET damage_value = 12, description = '12ダメージを2回与える' WHERE id = 28; -- 骨投げ
UPDATE skills_master SET change_armor = 80, description = '自身のアーマーを80追加する' WHERE id = 30; -- 執念
UPDATE skills_master SET damage_value = 45, description = '敵に45ダメージを与える' WHERE id = 33; -- シャドウボール
UPDATE skills_master SET damage_value = 20, description = '敵全体に20ダメージを与える' WHERE id = 38; -- 枝の鞭
UPDATE skills_master SET damage_value = 60, description = '味方全体を60回復する' WHERE id = 39; -- 癒しの葉
UPDATE skills_master SET change_armor = 60, description = '味方のアーマーを60追加する' WHERE id = 40; -- 聖なる液
UPDATE skills_master SET damage_value = 50, description = '敵に50ダメージを与える' WHERE id = 41; -- 天罰
UPDATE skills_master SET damage_value = 100, description = '自身のHPを100回復する' WHERE id = 42; -- 再生
UPDATE skills_master SET change_armor = 100, description = '自身のアーマーを100追加する' WHERE id = 43; -- 盾を構える
UPDATE skills_master SET damage_value = 45, description = '敵に45ダメージを与える' WHERE id = 44; -- 重斬
UPDATE skills_master SET damage_multiplier = 2, description = '素早さの2倍のダメージを与える' WHERE id = 46; -- エアスラッシュ
UPDATE skills_master SET damage_value = 40, description = '敵全体に40ダメージを与える' WHERE id = 49; -- ブレス
UPDATE skills_master SET change_armor = 150, description = '自身のアーマーを150追加する' WHERE id = 50; -- 火焔の鎧
UPDATE skills_master SET change_armor = 100, description = '自身のアーマーを100追加する' WHERE id = 53; -- 岩壁
UPDATE skills_master SET damage_value = 35, description = '敵全体に35ダメージを与える' WHERE id = 54; -- 地震
UPDATE skills_master SET damage_multiplier = 3, description = '素早さの3倍のダメージを与える' WHERE id = 55; -- 蒼天の雷
UPDATE skills_master SET damage_value = 40, description = '敵全体に40ダメージを与える' WHERE id = 61; -- 滅びの息吹
UPDATE skills_master SET damage_multiplier = 1, description = 'HP+アーマーと同じダメージを与え自身は死亡する' WHERE id = 63; -- 終焉の代償
UPDATE skills_master SET damage_value = 120, description = '敵全体に120ダメージを与える' WHERE id = 64; -- 星の呼び声
UPDATE skills_master SET change_atk = 50, change_speed = 50, description = '敵全体の攻撃力と素早さを半分にする' WHERE id = 65; -- 精神崩壊
UPDATE skills_master SET target_type = 'ALLY_SINGLE', description = '味方1体のHPを最大HPの30%回復する' WHERE id = 914; -- 応急手当

-- ---------- 敵編成 ----------
UPDATE enemy_parties SET weight = 10 WHERE id = 1; -- ハッピー単体（アーマーが高く長期戦になりやすいので出現率を下げる）
UPDATE enemy_parties SET monster_right_id = NULL, weight = 20 WHERE id = 16; -- ワイバーン+アースドレイク（3体だと強すぎるので2体に）
UPDATE enemy_parties SET floor = 0 WHERE id = 17; -- 黒龍（卵イベント専用にするため通常の抽選から外す）
