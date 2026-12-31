-- TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
-- SPDX-License-Identifier: GPL-3.0-only
-- Isaac Duo: second-screen snapshot. Run by the host (native_lua_state_duo.c) in the game's own
-- Lua state, a few times a second, between frames. It is not a mod: nothing is registered with
-- the game. The chunk returns a function; that function returns one text snapshot.
-- Lines "K\1field\1field..."; lists split by \2, sub-fields by \3.
local F, L, S = '\1', '\2', '\3'
local names, last = {}, {}
local run = { p = {} }           -- what we keep of this run, for each player
local function try(f, ...) local ok, r = pcall(f, ...) if ok then return r end return nil end
local function num(x) if type(x) ~= 'number' then return '' end
  if x == math.floor(x) and math.abs(x) < 1e9 then return string.format('%d', x) end
  return string.format('%.2f', x) end
local function str(x) if x == nil then return '' end x = tostring(x) return (x:gsub('[%c]', ' ')) end
local lang = 'en'
local function loc(cat, s)
  if type(s) ~= 'string' then return '' end
  if s:sub(1, 1) ~= '#' then return s end
  local r = try(Isaac.GetLocalizedString, cat, s:sub(2), lang)
  if type(r) == 'string' and r ~= '' then return r end
  return s:sub(2)
end
-- names of things by config, cached: {name, description, gfx}
local function item(cfg, id)
  local k = 'c' .. id
  local v = names[k]
  if v then return v end
  local c = try(cfg.GetCollectible, cfg, id)
  v = c and { loc('Items', c.Name), loc('Items', c.Description), str(c.GfxFileName), num(c.MaxCharges),
              num(try(function() return c.ChargeType end) or 0), num(c.Quality or 0), num(c.Type or 0) }
        or { '', '', '', '0', '0', '0', '0' }
  names[k] = v
  return v
end
local function trinket(cfg, id)
  local k = 't' .. id
  local v = names[k]
  if v then return v end
  local c = try(cfg.GetTrinket, cfg, id & 0x7fff)
  v = c and { loc('Items', c.Name), loc('Items', c.Description), str(c.GfxFileName) } or { '', '', '' }
  names[k] = v
  return v
end
local function cardof(cfg, id)
  local k = 'k' .. id
  local v = names[k]
  if v then return v end
  local c = try(cfg.GetCard, cfg, id)
  v = c and { loc('PocketItems', c.Name), loc('PocketItems', c.Description),
              str(try(function() return c.HudAnim end) or ''), num(try(function() return c.CardType end) or 0) }
        or { '', '', '', '0' }
  names[k] = v
  return v
end
local function pilleffect(cfg, eff)
  local k = 'p' .. eff
  local v = names[k]
  if v then return v end
  local c = try(cfg.GetPillEffect, cfg, eff)
  v = c and loc('PocketItems', c.Name) or ''
  names[k] = v
  return v
end

-- A pill colour as {name, ''} and its effect, or an empty name and effect while it is not known.
local function pill(cfg, pool, colour, p)
  if try(pool.IsPillIdentified, pool, colour) then
    local eff = try(pool.GetPillEffect, pool, colour, p)
    if eff and eff >= 0 then return { pilleffect(cfg, eff), '' }, num(eff) end
  end
  return { '', '' }, ''
end

-- EID's transformation list ("1,9") as names with how far along they are: "Guppy (1/3), Leviathan (0/3)"
local function sets(p, list)
  local tr = {}
  for t in string.gmatch(type(list) == 'string' and list or '', '[^,]+') do
    if t ~= '0' then
      local s = try(function()
        EID:evaluateTransformationProgress(t)
        local got = EID.TransformationProgress[EID:getPlayerID(p, true)]
        local max = EID.TransformationData[t] and EID.TransformationData[t].NumNeeded or 3
        return string.format('%s (%d/%d)', EID:getTransformationName(t), got and got[t] or 0, max)
      end)
      if s then tr[#tr + 1] = s end
    end
  end
  return table.concat(tr, ', ')
end

-- What EID says of something: {description, transformations, name}, kept until the player's collection changes (EID adds
-- how it goes with what Isaac holds). Without EID, or if it does not know the thing, nil.
local function eid(p, who, variant, id)
  if not (EID and EID.getDescriptionObj) then return nil end
  local k = table.concat({ 'e', variant, id, lang, who, tostring(last.n) }, ':')
  local v = names[k]
  if v == nil then
    local o = try(function() return EID:getDescriptionObj(5, variant, id) end)
    v = o and type(o.Description) == 'string' and o.Description ~= '' and { o.Description, sets(p, o.Transformation), str(o.Name) } or false
    names[k] = v
  end
  return v or nil
end

-- panel: the lower screen is up; view: which player it shows, from 0, or -1, who holds this device (their controller: mine); open: only the port's own mods are on, and then
-- achievements are not held back (isaac_duo_only_bundled_mods, android_jni.c); ask: something of Isaac's the player has
-- touched on the panel, to say all about: "c118" (collectible), "t5" (trinket), "k3" (card), "p2" (pill colour);
-- share: how much of the chance of a deal is the angels' (0 to 1); left: what was left in each room (duo_level.h).
-- Returns the snapshot, and what the top screen leaves to the lower one: 1 the things in hand, 2 the boss's bar.
return function(panel, view, open, ask, mine, share, left)
  local g = Game()
  -- the players there are to look at: Jacob and Esau, or people playing together. Not the ones that only follow
  -- (they have a parent), co-op babies, or the Tainted Forgotten's soul, who carries nothing of its own.
  local ps = {}
  for i = 0, g:GetNumPlayers() - 1 do
    local q = Isaac.GetPlayer(i)
    if q and (i == 0 or not (q.Parent or q:GetPlayerType() == 40 or try(function() return q:GetBabySkin() ~= -1 end))) then
      ps[#ps + 1] = q
    end
  end
  if #ps == 0 then return nil end
  local own = 0
  for i, q in ipairs(ps) do if q.ControllerIndex == mine then own = i - 1 break end end
  local vi = view and view >= 0 and math.min(view, #ps - 1) or own
  local p = ps[vi + 1]
  local cfg = Isaac.GetItemConfig()
  local lv = g:GetLevel()
  lang = try(function() return Options.Language end) or 'en'
  local seed = try(function() return g:GetSeeds():GetStartSeedString() end) or ''
  if seed ~= run.seed then                      -- a new run
    run = { seed = seed, p = {} }
    names = {}
  end
  local who = vi .. ':' .. p.InitSeed
  last = run.p[who] or { order = {}, have = {} }
  run.p[who] = last
  local t = {}
  local function add(...) t[#t + 1] = table.concat({ ... }, F) end

  -- run: seed, time (frames at 30/s), paused, difficulty, character
  add('G', seed, num(g.TimeCounter), g:IsPaused() and '1' or '0', num(g.Difficulty),
      num(p:GetPlayerType()), str(p:GetName()), lang, num(#ps), num(vi), num(own))
  -- stats, as the pause screen shows them
  -- the chances as the game's own HUD works them out: none where no deal can open, the rest shared between the devil and
  -- the angels; with Duality both rooms open, and one chance is both's
  local room = g:GetRoom()
  local deal = try(lv.CanSpawnDevilRoom, lv) and math.max(0, math.min(1, try(function() return room:GetDevilRoomChance() end) or 0)) or 0
  local angel, both = deal * math.max(0, math.min(1, share or 0)), false
  for i = 0, g:GetNumPlayers() - 1 do both = both or Isaac.GetPlayer(i):HasCollectible(498) end
  add('S', num(p.MoveSpeed), num(30 / (p.MaxFireDelay + 1)), num(p.Damage), num(p.TearRange / 40),
      num(p.ShotSpeed), num(p.Luck),
      num(both and deal or deal - angel), num(both and deal or angel),
      num(try(function() return lv:GetPlanetariumChance() end) or -1), both and '1' or '0')
  add('H', num(p:GetHearts()), num(p:GetMaxHearts()), num(p:GetSoulHearts()), num(p:GetBlackHearts()),
      num(p:GetBoneHearts()), num(p:GetGoldenHearts()), num(p:GetEternalHearts()), num(p:GetBrokenHearts()),
      num(p:GetRottenHearts()), num(try(function() return p:GetHeartLimit() end) or 12), num(p:GetExtraLives()))
  add('C', num(p:GetNumCoins()), num(p:GetNumBombs()), num(p:GetNumKeys()), p:HasGoldenKey() and '1' or '0',
      p:HasGoldenBomb() and '1' or '0', num(try(function() return p:GetPoopMana() end) or 0))
  -- floor; the mirror's world, the mine's escape and the like are a floor of their own under the same numbers: which one it is
  local here, at = lv:GetCurrentRoomDesc(), lv:GetCurrentRoomIndex()
  if here and at >= 0 then
    for i = 0, 2 do local d = try(lv.GetRoomByIdx, lv, at, i); if d and d.Data and d.ListIndex == here.ListIndex then last.dim = i break end end
  end
  local curses = lv:GetCurses()
  add('F', num(lv:GetStage()), num(lv:GetStageType()), str(lv:GetName()), num(curses),
      str(try(function() return lv:GetCurseName() end) or ''), num(lv:GetCurrentRoomIndex()),
      num(room:GetType()), room:IsClear() and '1' or '0', num(last.dim or 0),
      num(try(function() return room:GetBackdropType() end) or 0), try(function() return room:IsMirrorWorld() end) and '1' or '0')
  -- active items: slot, id, charge, battery charge, max, name, description, gfx, charge type
  local act = {}
  for s = 0, 3 do
    local id = p:GetActiveItem(s)
    if id and id > 0 then
      local v = item(cfg, id)
      act[#act + 1] = table.concat({ num(s), num(id), num(p:GetActiveCharge(s)), num(p:GetBatteryCharge(s)),
        v[4], v[1], v[2], v[3], v[5] }, S)
    end
  end
  add('A', table.concat(act, L))
  -- pocket: card/rune id or pill colour, per slot (0..3)
  local pool = g:GetItemPool()
  local pk = {}
  for s = 0, 3 do
    local c, pc = p:GetCard(s), p:GetPill(s)
    if c and c > 0 then
      local v = cardof(cfg, c)
      pk[#pk + 1] = table.concat({ num(s), 'card', num(c), v[1], v[2], v[3], v[4] }, S)
    elseif pc and pc > 0 then
      local v, eff = pill(cfg, pool, pc, p)
      pk[#pk + 1] = table.concat({ num(s), 'pill', num(pc), v[1], eff ~= '' and '1' or '0', eff }, S)
    end
  end
  add('P', table.concat(pk, L))
  -- trinkets
  local tr = {}
  for s = 0, 1 do
    local id = p:GetTrinket(s)
    if id and id > 0 then
      local v = trinket(cfg, id)
      tr[#tr + 1] = table.concat({ num(s), num(id), v[1], v[2], v[3] }, S)
    end
  end
  add('T', table.concat(tr, L))
  -- passive collection, in the order this run picked it up (id order for what was there before)
  local n = p:GetCollectibleCount()
  if n ~= last.n then
    last.n = n
    local have, order = {}, {}
    local max = cfg:GetCollectibles().Size - 1
    for id = 1, max do
      if p:HasCollectible(id, true) then have[id] = p:GetCollectibleNum(id, true) end
    end
    for _, id in ipairs(last.order) do if have[id] then order[#order + 1] = id end end
    local seen = {}
    for _, id in ipairs(order) do seen[id] = true end
    for id = 1, max do if have[id] and not seen[id] then order[#order + 1] = id end end
    last.order = order
    local it = {}
    for _, id in ipairs(order) do
      local v = item(cfg, id)
      if v[7] ~= '3' then        -- actives are shown with the active slots
        it[#it + 1] = table.concat({ num(id), num(have[id]), v[1], v[2], v[3], v[6] }, S)
      end
    end
    last.items = table.concat(it, L)
  end
  add('I', last.items or '')
  -- bosses alive in this room: the VS screen's boss id, then each kind: hit points, max hit points, and the bar and icon
  -- Enhanced Boss Bars gives it (its files' paths), when that mod is on
  local rt, clear = room:GetType(), room:IsClear()
  local bl, by = {}, {}
  for _, e in ipairs(try(Isaac.GetRoomEntities) or {}) do
    if try(function() return e:IsBoss() and not e:IsDead() and e.MaxHitPoints > 0 end) then
      local k = e.Type .. '.' .. e.Variant
      local b = by[k]
      if not b then
        b = { hp = 0, max = 0 }
        by[k] = b; bl[#bl + 1] = b
        local en = HPBars and try(function() return HPBars.currentBosses[GetPtrHash(e)] end)
        if en then
          b.icon = type(en.currentIcon) == 'string' and en.currentIcon or nil
          b.bar = try(function() return en.barStyle.sprite end)
          b.anm = try(function() return en.barStyle.barAnm2 end)
          b.moves = try(function() return en.barStyle.barAnimationType == 'Animated' end)
        end
      end
      b.hp = b.hp + e.HitPoints; b.max = b.max + e.MaxHitPoints
    end
  end
  for i, b in ipairs(bl) do bl[i] = table.concat({ num(b.hp), num(b.max), str(b.icon), str(b.bar), str(b.anm), b.moves and '1' or '0' }, S) end
  add('B', num(try(function() return room:GetBossID() end) or 0), table.concat(bl, L), clear and '1' or '0')
  local fight = rt == 5 and not clear               -- RoomType.ROOM_BOSS: its page comes before any other

  -- the card: the nearest pedestal, trinket, card or pill, from near or, a pedestal in a treasure room, from anywhere;
  -- if there is none, whatever else External Item Descriptions is telling about (a machine, a beggar...).
  -- kind, id, quality, name, gfx, description, price, transformations, pill effect. The description is that mod's, for
  -- the languages the panel has no words of its own for, or the game's line. Hidden stays hidden: under the Curse of the
  -- Blind, or a red "?" on the alternate floors, the id is sent as 0; so does the back of a card in a shop.
  local card = false
  if not fight then
    local best, bd, kind
    for v, k in pairs({ [100] = 'c', [350] = 't', [300] = 'k', [70] = 'p' }) do      -- PickupVariant
      for _, x in ipairs(try(Isaac.FindByType, 5, v) or {}) do
        local pk = x.SubType and x.SubType ~= 0 and try(function() return x:ToPickup() end)
        if pk and (v == 100 or v == 350 or pk.Price == 0) and not try(function() return pk:IsDead() end) then
          local dist = (x.Position - p.Position):Length()
          if (dist <= (last.card and 215 or 200) or v == 100 and rt == 4) and (not best or dist < bd) then best, bd, kind = x, dist, k end
        end
      end
    end
    if best then
      card = true
      local id, pk = best.SubType, best:ToPickup()
      local price, hidden = num(try(function() return pk.Price end) or 0), false
      if kind == 'c' then
        hidden = (lv:GetCurses() & 64) > 0        -- LevelCurse.CURSE_OF_BLIND
            or (EID and EID.IsAltChoice and try(function() return EID:IsAltChoice(pk) end)) or false
      end
      if hidden then
        add('X', table.concat({ 'c', '0', '0', '', '', '', price, '', '' }, S))
      else
        local v, eff = nil, ''
        if kind == 'c' then v = item(cfg, id)
        elseif kind == 't' then v = trinket(cfg, id)
        elseif kind == 'k' then v = cardof(cfg, id)
        else v, eff = pill(cfg, pool, id, p) end
        local x = (kind ~= 'p' or eff ~= '') and eid(p, who, best.Variant, id) or {}
        add('X', table.concat({ kind, num(id), kind == 'c' and v[6] or '', v[1], (kind == 'c' or kind == 't') and v[3] or '',
            str(x[1] or v[2]), price, str(x[2]), eff }, S))
      end
    else
      local e = EID and EID.isaacDuoSeen
      if e and e.ObjType ~= 5 and (EID.GameRenderCount or 0) - (EID.isaacDuoAt or 0) <= 30
          and try(function() return e.Entity:Exists() end) ~= false then
        card = true
        add('X', table.concat({ 'o', num(e.ObjSubType or 0), '', str(e.Name), '', str(e.Description), '0', '', '' }, S))
      end
    end
  end
  last.card = card

  -- something of Isaac's, touched on the panel
  if type(ask) == 'string' and ask ~= '' then
    local id = tonumber(ask:sub(2)) or 0
    local variant = ({ c = 100, t = 350, k = 300, p = 70 })[ask:sub(1, 1)]
    local x = variant and id > 0 and eid(p, who, variant, id)
    if x then add('D', ask, str(x[1]), str(x[2]), ask:sub(1, 1) == 'c' and item(cfg, id)[6] or '') end
  end

  -- the clock's goals: beating Mom before one opens the Boss Rush, Mom's Heart before the other the way to Hush (the
  -- game's own limits, which depend on the path); 0 when they no longer count. And whether Isaac is alive.
  local st, greed = lv:GetStage(), try(function() return g:IsGreedMode() end)
  add('K', num(not greed and st <= 6 and g.BossRushParTime or 0), num(not greed and st <= 8 and not (st >= 7 and lv:GetStageType() >= 4) and g.BlueWombParTime or 0),
      p:IsDead() and '1' or '0')

  -- What the lower screen tells is not told over the top screen too, as if the game had always had two: while EID's text
  -- is on the card it is not drawn above (one person playing; what EID writes about no thing in particular stays). Without a
  -- lower screen everything is as in the original. Only drawing is held, here in memory: the mods' files are untouched.
  if EID and EID.printDescription then
    if not EID.isaacDuoPrint then
      EID.isaacDuoPrint = EID.printDescription
      EID.printDescription = function(self, desc, ...)
        if EID.isaacDuoOn and type(desc) == 'table' and desc.Entity then
          EID.isaacDuoSeen, EID.isaacDuoAt = desc, EID.GameRenderCount or 0
          return false
        end
        return EID.isaacDuoPrint(self, desc, ...)
      end
    end
    EID.isaacDuoOn = panel and not fight and (#ps == 1 or #ps == 2 and ps[1]:GetPlayerType() == 19)   -- Jacob, with Esau
    if not EID.isaacDuoOn then EID.isaacDuoSeen = nil end
    -- EID warns at the start of a run that achievements are off, guessing it from what is unlocked. It does not know
    -- about this port, where they are on: with only our mods it is told so, and a warning already up is taken down.
    if EID.isaacDuoOpen == nil and EID.AreAchievementsAllowed then
      local guess = EID.AreAchievementsAllowed
      EID.AreAchievementsAllowed = function(self, ...) return EID.isaacDuoOpen or guess(self, ...) end
      if open and g:GetFrameCount() < 300 then try(EID.hidePermanentText, EID) end
    end
    EID.isaacDuoOpen = open and true or false
  end
  -- the same with Enhanced Boss Bars, asked by its own question of whether to stay out of a fight
  if HPBars and HPBars.isIgnoreMegaSatanFight then
    if not HPBars.isaacDuoAsk then
      HPBars.isaacDuoAsk = HPBars.isIgnoreMegaSatanFight
      HPBars.isIgnoreMegaSatanFight = function(self, ...) return HPBars.isaacDuoOn or HPBars.isaacDuoAsk(self, ...) end
    end
    HPBars.isaacDuoOn = panel and fight and #bl > 0
  end
  -- floor map: rebuilt when the room changes, and every second for map reveals
  local cur = lv:GetCurrentRoomIndex()
  last.tick = (last.tick or 0) + 1
  if cur ~= last.room or last.tick % 4 == 0 or not last.map then
    last.room = cur
    local rooms, r, lef = lv:GetRooms(), {}, {}
    for i, l in string.gmatch(left or '', '(%d+)=([^;]*);') do      -- the map tells runes from cards: 5.300r.33
      lef[tonumber(i)] = l:gsub('5%.300%.(%d+)', function(c) return cardof(cfg, tonumber(c))[4] == '2' and '5.300r.' .. c or nil end)
    end
    for i = 0, rooms.Size - 1 do
      local d = rooms:Get(i)
      local same = d and d.Data and d.SafeGridIndex >= 0 and try(lv.GetRoomByIdx, lv, d.SafeGridIndex, last.dim or 0)
      if same and same.ListIndex == d.ListIndex then        -- those of this one
        r[#r + 1] = table.concat({ num(d.GridIndex), num(d.SafeGridIndex), num(d.Data.Type), num(d.Data.Shape),
          num(d.DisplayFlags), d.Clear and '1' or '0', num(d.VisitedCount), num(d.Flags), num(d.Data.Subtype), lef[d.ListIndex] or '' }, S)
      end
    end
    local desc = lv:GetCurrentRoomDesc()
    last.map = table.concat({ 'R', num(cur), num(desc and desc.SafeGridIndex or -1), table.concat(r, L) }, F)
  end
  t[#t + 1] = last.map
  return table.concat(t, '\n'), (#ps == 1 and 1 or 0) + (fight and #bl > 0 and 2 or 0)
end
