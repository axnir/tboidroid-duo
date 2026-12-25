/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
'use strict';
/* TboiDroid Duo: how each character is unlocked, by PlayerType, in this project's own words; the names of bosses and
 * things, as the game has them in each language. The game's page says it of a few ("Unlocked by holding 55+ pennies").
 * Black Judas, Lazarus Risen, the Soul and Esau come with theirs. */
const UNLOCK = {
  en: {
    1: 'Have 7 heart containers or more at once.', 2: 'Hold 55 coins or more at once.', 3: 'Beat Satan.', 4: "Beat Mom's Heart 10 times.",
    5: 'Pick up no hearts for two floors in a row.', 6: 'Clear two floors in a row without being hurt.', 7: 'Make 3 deals with the Devil in one run.',
    8: 'Have 4 soul hearts or more at once.', 9: "Beat Mom's Heart.", 10: 'Die in a sacrifice room while carrying the Missing Poster.',
    13: 'Beat Greed Mode as Azazel.', 14: 'Put 1000 coins, in all, in the Greed Mode machine.', 15: 'Beat Mega Satan.',
    16: "With The Lamb beaten before: beat the first boss within a minute, carry the Broken Shovel to the Boss Rush and win it, and dig with Mom's Shovel at the mound of earth in the Dark Room.",
    18: "Beat Mom's Heart on hard as Lazarus, without losing a life.", 19: 'Beat Mother.',
    tainted: "Get to Home as {who}. In the hall before Mom's room, open the hidden closet on the left with the Red Key or a Cracked Key.",
  },
  es: {
    1: 'Ten 7 contenedores de corazón o más a la vez.', 2: 'Lleva 55 monedas o más a la vez.', 3: 'Derrota a Satán.', 4: 'Derrota 10 veces al Corazón de Mamá.',
    5: 'No cojas corazones en dos pisos seguidos.', 6: 'Supera dos pisos seguidos sin que te hagan daño.', 7: 'Haz 3 pactos con el Diablo en una partida.',
    8: 'Ten 4 corazones de alma o más a la vez.', 9: 'Derrota al Corazón de Mamá.', 10: 'Muere en una sala del sacrificio llevando el Cartel de Desaparecido.',
    13: 'Supera el modo Codicia con Azazel.', 14: 'Mete 1000 monedas, en total, en la máquina del modo Codicia.', 15: 'Derrota a Mega Satán.',
    16: 'Con El Cordero ya derrotado: vence al primer jefe en menos de un minuto, lleva la Pala rota al Boss Rush y supéralo, y cava con la Pala de Mamá en el montón de tierra del Cuarto Oscuro.',
    18: 'Derrota al Corazón de Mamá en difícil con Lázaro, sin perder una vida.', 19: 'Derrota a Madre.',
    tainted: 'Llega a Casa con {who}. En el pasillo de antes del cuarto de Mamá, abre el armario oculto de la izquierda con la Llave roja o una Llave rota.',
  },
  fr: {
    1: 'Aie au moins 7 réceptacles de cœur à la fois.', 2: 'Aie au moins 55 pièces à la fois.', 3: 'Bats Satan.', 4: 'Bats 10 fois Le Cœur de Maman.',
    5: 'Ne ramasse aucun cœur pendant deux étages de suite.', 6: 'Finis deux étages de suite sans être blessé.', 7: 'Conclus 3 pactes avec le Diable en une partie.',
    8: "Aie au moins 4 cœurs d'âme à la fois.", 9: 'Bats Le Cœur de Maman.', 10: "Meurs dans une salle de sacrifice en portant l'Avis de Recherche.",
    13: 'Finis le mode Avarice avec Azazel.', 14: 'Mets 1000 pièces, en tout, dans la machine du mode Avarice.', 15: 'Bats Méga Satan.',
    16: 'Une fois Le Bélier battu : bats le premier boss en moins d\'une minute, porte la Pelle Brisée au Boss Rush et gagne-le, puis creuse avec la Pelle de Maman le tas de terre de la Chambre Noire.',
    18: 'Bats Le Cœur de Maman en difficile avec Lazare, sans perdre une vie.', 19: 'Bats Mère.',
    tainted: 'Va à la Maison avec {who}. Dans le couloir avant la chambre de Maman, ouvre le placard caché à gauche avec la Clé Rouge ou une Clé Brisée.',
  },
  de: {
    1: 'Habe mindestens 7 Herzcontainer auf einmal.', 2: 'Habe mindestens 55 Münzen auf einmal.', 3: 'Besiege Satan.', 4: 'Besiege Mamas Herz 10-mal.',
    5: 'Sammle zwei Ebenen lang kein Herz auf.', 6: 'Schaffe zwei Ebenen in Folge ohne Schaden.', 7: 'Schließe 3 Teufelspakte in einem Lauf.',
    8: 'Habe mindestens 4 Seelenherzen auf einmal.', 9: 'Besiege Mamas Herz.', 10: 'Stirb in einem Opferraum, während du das Fehlende Poster trägst.',
    13: 'Schaffe den Gier-Modus mit Azazel.', 14: 'Wirf insgesamt 1000 Münzen in den Automaten im Gier-Modus.', 15: 'Besiege Mega-Satan.',
    16: 'Wenn Das Lamm schon besiegt ist: Besiege den ersten Boss in unter einer Minute, bring die Kaputte Schaufel zum Boss Rush und gewinne ihn. Grabe dann mit Mamas Schaufel im Erdhügel im Dunklen Raum.',
    18: 'Besiege Mamas Herz auf Schwer mit Lazarus, ohne ein Leben zu verlieren.', 19: 'Besiege Mutter.',
    tainted: 'Geh mit {who} nach Hause. Öffne im Flur vor Mamas Zimmer links den versteckten Schrank mit dem Roten oder einem Rissigen Schlüssel.',
  },
  ru: {
    1: 'Собери 7 или больше контейнеров сердец сразу.', 2: 'Накопи 55 или больше монет сразу.', 3: 'Победи Сатану.', 4: 'Победи Сердце Мамы 10 раз.',
    5: 'Не подбирай сердца два этажа подряд.', 6: 'Пройди два этажа подряд без урона.', 7: 'Заключи 3 сделки с Дьяволом за один забег.',
    8: 'Собери 4 или больше сердец души сразу.', 9: 'Победи Сердце Мамы.', 10: 'Умри в комнате жертв с Плакатом пропавшего.',
    13: 'Пройди режим жадности за Азазеля.', 14: 'Опусти всего 1000 монет в автомат режима жадности.', 15: 'Победи Мега Сатану.',
    16: 'После победы над Агнцем: победи первого босса за минуту, донеси Сломанную лопату до Босс-раша и пройди его, а потом копай Маминой лопатой холмик в Тёмной Комнате.',
    18: 'Победи Сердце Мамы на высокой сложности за Лазаря, не потеряв жизни.', 19: 'Победи Матерь.',
    tainted: 'Дойди до Дома за персонажа: {who}. В коридоре перед комнатой Мамы открой слева тайный чулан Красным или Треснувшим ключом.',
  },
  zh: {
    1: '同时拥有 7 个或更多心之容器。', 2: '同时持有 55 枚或更多硬币。', 3: '击败撒旦。', 4: '击败妈妈的心 10 次。',
    5: '连续两层不拾取任何心。', 6: '连续两层不受伤通关。', 7: '在一局中与恶魔做 3 次交易。',
    8: '同时拥有 4 颗或更多魂心。', 9: '击败妈妈的心。', 10: '带着失踪海报死在献祭房里。',
    13: '用阿撒泻勒通关贪婪模式。', 14: '累计向贪婪模式的老虎机投入 1000 枚硬币。', 15: '击败超级撒旦。',
    16: '在击败羔羊后：一分钟内击败第一个 Boss，带着破碎的铲子完成 Boss Rush，并在黑暗房的土堆处用妈妈的铲子挖掘。',
    18: '用拉撒路在困难难度无伤击败妈妈的心。', 19: '击败母亲。',
    tainted: '用{who}抵达“家”。在妈妈房间前的走廊里，用红钥匙或裂开的钥匙打开左侧的隐藏壁橱。',
  },
};
/** How to get a character that is still locked, or ''. */
function howToUnlock(type, name) {
  const t = UNLOCK[Strings.lang] || UNLOCK.en;
  return (type >= 21 ? t.tainted.replace('{who}', name) : t[type]) || '';
}
