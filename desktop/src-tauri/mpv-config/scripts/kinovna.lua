-- Kinovna: "next episode" prompt at the end of an episode and end of playback.
--
-- After loading a file the app sends `script-message-to kinovna setup <json>`:
--   { "next": true|false, "texts": { "next_in": "Next episode in %d s", "hint": "Enter – play now · Esc – cancel" } }
-- The prompt is shown during the last LEAD seconds. After the file ends the script either asks the app
-- for the next episode (`script-message kinovna-next`, the app loads it via `loadfile`),
-- or quits mpv (mpv runs with --idle=yes so the window does not close between episodes).

local mp = require 'mp'
local utils = require 'mp.utils'
local assdraw = require 'mp.assdraw'

-- seconds before the end when the prompt is shown
local LEAD = 20
-- if the app does not load another file, mpv quits after this time
local NEXT_TIMEOUT = 15

-- app colors (app.css)
local function color(hex)
  return string.format('&H%s%s%s&', hex:sub(5, 6), hex:sub(3, 4), hex:sub(1, 2))
end
local SURFACE, LINE, TEXT, MUTED, ACCENT = color('101017'), color('2a2a38'), color('ececf3'), color('9a9aad'), color('f5b83d')

local texts = { next_in = 'Next episode in %d s', hint = 'Enter – play now · Esc – cancel' }
local state = {}
local overlay = mp.create_osd_overlay('ass-events')

local function reset()
  if state.timer then state.timer:kill() end
  state = { next = false, dismissed = false, requested = false, shown = false, remaining = LEAD }
end

local function hide()
  if not state.shown then return end
  state.shown = false
  overlay:remove()
  mp.remove_key_binding('kinovna-next')
  mp.remove_key_binding('kinovna-cancel')
end

local function render()
  local w, h = mp.get_osd_size()
  if not w or w <= 0 or h <= 0 then return end
  local s = h / 1080
  local bw, bh, pad = 520 * s, 132 * s, 28 * s
  local x, y = w - bw - 48 * s, h - bh - 150 * s
  local frac = math.max(0, math.min(1, state.remaining / LEAD))
  local a = assdraw.ass_new()

  a:new_event()
  a:pos(0, 0)
  a:append(string.format([[{\bord%.1f\shad0\1c%s\3c%s\1a&H08&}]], 1.5 * s, SURFACE, LINE))
  a:draw_start()
  a:round_rect_cw(x, y, x + bw, y + bh, 20 * s)
  a:draw_stop()

  a:new_event()
  a:pos(0, 0)
  a:append(string.format([[{\bord0\shad0\1c%s}]], ACCENT))
  a:draw_start()
  a:round_rect_cw(x + pad, y + bh - 22 * s, x + pad + (bw - 2 * pad) * frac, y + bh - 16 * s, 3 * s)
  a:draw_stop()

  a:new_event()
  a:an(7)
  a:pos(x + pad, y + 22 * s)
  a:append(string.format([[{\fs%d\b1\bord0\shad0\1c%s}%s]], math.floor(36 * s), TEXT,
    string.format(texts.next_in, math.ceil(state.remaining))))

  a:new_event()
  a:an(7)
  a:pos(x + pad, y + 70 * s)
  a:append(string.format([[{\fs%d\bord0\shad0\1c%s}%s]], math.floor(24 * s), MUTED, texts.hint))

  overlay.res_x, overlay.res_y = w, h
  overlay.data = a.text
  overlay:update()
end

local function request_next()
  if state.requested then return end
  state.requested = true
  hide()
  mp.commandv('script-message', 'kinovna-next')
  state.timer = mp.add_timeout(NEXT_TIMEOUT, function() mp.command('quit') end)
end

local function dismiss()
  state.dismissed = true
  hide()
end

local function show()
  if not state.shown then
    state.shown = true
    mp.add_forced_key_binding('ENTER', 'kinovna-next', request_next)
    mp.add_forced_key_binding('ESC', 'kinovna-cancel', dismiss)
  end
  render()
end

mp.register_script_message('setup', function(json)
  local data = utils.parse_json(json or '')
  if type(data) ~= 'table' then return end
  state.next = data.next == true
  if type(data.texts) == 'table' then
    for key, value in pairs(data.texts) do texts[key] = value end
  end
end)

mp.observe_property('time-remaining', 'number', function(_, remaining)
  if not remaining or not state.next or state.dismissed or state.requested or remaining > LEAD then
    hide()
    return
  end
  state.remaining = remaining
  show()
end)

mp.observe_property('osd-dimensions', 'native', function()
  if state.shown then render() end
end)

mp.register_event('start-file', function()
  hide()
  reset()
end)

mp.register_event('end-file', function(event)
  -- `stop` = replaced by the next file, `error` is handled by the app
  if event.reason ~= 'eof' then return end
  if state.next and not state.dismissed then
    request_next()
  else
    mp.command('quit')
  end
end)

reset()
