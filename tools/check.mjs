#!/usr/bin/env node
/**
 * ตรวจแกนของแอปบนคอม ไม่ต้องมีมือถือ (`npm run app:check` ใน Web/)
 *
 *  ① ทดสอบย่อย: ตัวอ่าน JSON ตัวตัดข้อความ ไฟล์แคช สถานะเดินเก็บ
 *  ② เส้นทางเดิน: ลำดับจุดที่แอปเรียง ต้องตรงกับ `routeSort()` ของหน้าสำรวจบนเว็บทุกจุด
 *     ดึงโค้ดเว็บตัวจริงมารัน ไม่ได้ลอกสูตรมาไว้ที่นี่ เว็บแก้สูตรเมื่อไหร่ ข้อนี้ตกทันที
 *     ตรวจทั้งชุดสาธารณะ (จากเว็บจริง) และชุดเต็ม (จาก Web/data เท่าที่สมาชิกกิลด์เห็น)
 *  ③ ล็อกอินกับดึงเมือง กับเซิร์ฟเวอร์จำลองบนเครื่อง (รหัสผิด 2 ชั้น ออกจากระบบ gzip)
 *
 * ต้องรัน `node App/tools/make-seed.mjs` ก่อนอย่างน้อยหนึ่งครั้ง
 */
import fs from 'node:fs'
import http from 'node:http'
import path from 'node:path'
import zlib from 'node:zlib'
import { createRequire } from 'node:module'
import { spawn, spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { JAVA, JAVAC } from './sdk.mjs'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const APP = path.resolve(HERE, '..')
const WEB = path.resolve(APP, '..', 'Web')
const BUILD = path.join(APP, 'build')
const CLASSES = path.join(BUILD, 'jvm')
const SEED = path.join(BUILD, 'seed-json')
const FULL = path.join(BUILD, 'check-json')
// repo สาธารณะของแอปไม่มีโฟลเดอร์ Web: ข้อที่ต้องเทียบกับโค้ดของเว็บจะถูกข้าม (ใน repo หลักตรวจครบทุกข้อ)
const hasWeb = fs.existsSync(path.join(WEB, 'app', 'pages', '[city]', 'exploration.vue'))
const ts = hasWeb ? createRequire(path.join(WEB, 'package.json'))('typescript') : null

function fail(msg) {
  console.error('🔴 ' + msg)
  console.log('APP-CHECK ตก')
  process.exit(1)
}
function javaFiles(dir) {
  const out = []
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name)
    if (e.isDirectory()) out.push(...javaFiles(p))
    else if (e.name.endsWith('.java')) out.push(p)
  }
  return out
}
function java(args) {
  const r = spawnSync(JAVA, ['-Dfile.encoding=UTF-8', '-cp', CLASSES, 'com.jomyutguide.walker.core.CoreTest', ...args], {
    encoding: 'utf8',
    maxBuffer: 64 << 20,
  })
  if (r.status !== 0) fail(`ตัวทดสอบ ${args[0]} ล้ม\n${r.stdout}\n${r.stderr}`)
  return r.stdout
}

if (!fs.existsSync(path.join(SEED, 'order.txt'))) fail('ยังไม่มีชุดเริ่มต้น รัน node App/tools/make-seed.mjs ก่อน')

// ── คอมไพล์แกน (เฉพาะส่วนที่ไม่พึ่ง Android) กับตัวทดสอบ ──
fs.rmSync(CLASSES, { recursive: true, force: true })
fs.mkdirSync(CLASSES, { recursive: true })
const sources = [...javaFiles(path.join(APP, 'src', 'com', 'jomyutguide', 'walker', 'core')), ...javaFiles(path.join(APP, 'test'))]
const jc = spawnSync(JAVAC, ['--release', '8', '-Xlint:-options', '-encoding', 'UTF-8', '-d', CLASSES, ...sources], { encoding: 'utf8' })
if (jc.status !== 0) fail('คอมไพล์ไม่ผ่าน\n' + jc.stdout + jc.stderr)

// ── ① ทดสอบย่อย ──
console.log('① ' + java(['unit']).trim())

// ── ② เส้นทางเดินเทียบกับโค้ดเว็บ ──
fs.rmSync(FULL, { recursive: true, force: true })
fs.mkdirSync(FULL, { recursive: true })
if (!hasWeb) {
  // ไม่มีซอร์สเว็บให้เทียบ: ทำชุดเต็มจำลองของหางโจวจากชุดสาธารณะ ให้ข้อ ③ มีของสองระดับไว้ทดสอบ
  const pub = JSON.parse(fs.readFileSync(path.join(SEED, 'hangzhou.json'), 'utf8'))
  const gp = pub.exploration.gamePoints
  pub.isMember = true
  pub.isGuild = true
  pub.exploration.gamePoints = { ...gp, hiddenCount: 0, points: [...gp.points, { sn: 99999999, cat: 'chest', coords: [1, 1], z: 1 }] }
  fs.writeFileSync(path.join(FULL, 'hangzhou.json'), JSON.stringify(pub))
  console.log('② ข้าม: ไม่มีซอร์สของเว็บในโฟลเดอร์นี้ (การเทียบเส้นทางกับหน้าเว็บทำใน repo หลัก)')
} else {
const vue = fs.readFileSync(path.join(WEB, 'app', 'pages', '[city]', 'exploration.vue'), 'utf8').split(/\r?\n/)
const from = vue.findIndex((l) => l.startsWith('const ROUTE_K'))
const fn = vue.findIndex((l, i) => i > from && l.startsWith('function routeSort('))
const to = vue.findIndex((l, i) => i > fn && l === '}')
if (from < 0 || fn < 0 || to < 0) fail('หา routeSort() ในหน้าสำรวจของเว็บไม่เจอ โครงไฟล์เปลี่ยน ต้องดูใหม่ว่าแอปยังเรียงตรงกับเว็บไหม')
const js = ts.transpileModule(vue.slice(from, to + 1).join('\n'), { compilerOptions: { target: 'ES2020' } }).outputText
const routeSort = new Function(js + '\nreturn routeSort')()

/** สร้างแถวแบบเดียวกับ `rows` ในหน้าสำรวจ แล้วเรียงด้วยโค้ดเว็บ คืนคีย์ตามลำดับ */
function webOrder(city) {
  const ex = city.exploration
  const points = ex.gamePoints.points
  const twin = new Set(points.filter((p) => p.has).map((p) => p.has))
  const details = [...(ex.puzzles ?? []), ...(ex.chests ?? [])]
  const rows = [
    ...details.filter((d) => !twin.has(d.id) && d.coords).map((d) => ({ key: `${city.id}-${d.id}`, coords: d.coords, z: d.z })),
    ...points.map((p) => ({ key: `${city.id}-gp-${p.sn}`, coords: p.coords, z: p.z, where: p.where })),
  ]
  return routeSort(rows).map((r) => r.key.slice(city.id.length + 1))
}

const ids = fs.readFileSync(path.join(SEED, 'order.txt'), 'utf8').split(',').filter(Boolean)
let compared = 0
let followed = 0
const NOORD = path.join(path.dirname(FULL), 'check-noorder')
fs.rmSync(NOORD, { recursive: true, force: true })
fs.mkdirSync(NOORD, { recursive: true })
let cities = 0
let slowest = 0
for (const id of ids) {
  // ชุดเต็ม = ไฟล์ข้อมูลของเว็บ ห่อให้หน้าตาเหมือนคำตอบที่สมาชิกกิลด์ได้
  const raw = JSON.parse(fs.readFileSync(path.join(WEB, 'data', `${id}.json`), 'utf8'))
  const full = { ...raw, isMember: true, isGuild: true }
  full.exploration = { ...raw.exploration, gamePoints: { ...raw.exploration.gamePoints, hiddenCount: 0 } }
  fs.writeFileSync(path.join(FULL, `${id}.json`), JSON.stringify(full))

  // ชุดสาธารณะที่ตัดลำดับของเซิร์ฟเวอร์ออก: ให้ทางสำรอง (แอปเรียงเอง) ถูกทดสอบกับชุดย่อยด้วย เหมือนก่อนเว็บส่งลำดับมา
  const seedCity = JSON.parse(fs.readFileSync(path.join(SEED, `${id}.json`), 'utf8'))
  const bare = { ...seedCity, exploration: { ...seedCity.exploration, gamePoints: { ...seedCity.exploration.gamePoints, order: undefined } } }
  fs.writeFileSync(path.join(NOORD, `${id}.json`), JSON.stringify(bare))

  for (const [label, file] of [['สาธารณะ', path.join(SEED, `${id}.json`)], ['สาธารณะ เรียงเอง', path.join(NOORD, `${id}.json`)], ['เต็ม', path.join(FULL, `${id}.json`)]]) {
    const city = JSON.parse(fs.readFileSync(file, 'utf8'))
    // 4 ธ.ค. 2026: เว็บส่งลำดับเดินมาเอง (`gamePoints.order` คิดทั้งแมพแล้วตัดตามสิทธิ์) แอปต้องเรียงตามนั้นทุกตำแหน่ง
    // คำตอบที่ไม่มีลำดับ (เว็บรุ่นเก่า หรือชุดเต็มที่ทำจากไฟล์ข้อมูลตรงนี้) = ทางสำรอง ต้องตรงกับ routeSort() ของหน้าสำรวจ
    const served = city.exploration.gamePoints.order
    const hasOrder = Array.isArray(served) && served.length > 0
    const want = hasOrder ? served : webOrder(city)
    if (hasOrder) followed += served.length
    const lines = java(['dump', file]).split(/\r?\n/).filter(Boolean)
    const meta = lines.pop()
    const got = lines
    const ms = Number(/ms=(\d+)/.exec(meta)?.[1] ?? 0)
    if (ms > slowest) slowest = ms
    if (got.length !== want.length) fail(`${id} (${label}) จำนวนจุดไม่ตรง แอป ${got.length} เว็บ ${want.length}`)
    const bad = got.findIndex((k, i) => k !== want[i])
    if (bad >= 0) fail(`${id} (${label}) ลำดับเส้นทางต่างจากเว็บที่จุดที่ ${bad + 1}: แอป ${got[bad]} เว็บ ${want[bad]}`)
    compared += got.length
  }
  cities++
}
console.log(`② เส้นทางตรงกับเว็บ ${cities} เมือง ${compared} จุด (ตามลำดับของเซิร์ฟเวอร์ ${followed} จุด ที่เหลือเรียงเองตรงกับหน้าสำรวจ · แปลงช้าสุด ${slowest} ms บนคอม)`)
}

// ── ③ ④ เซิร์ฟเวอร์จำลองบนเครื่อง: ล็อกอิน + ประตูของแอป ──
// ประตูของแอปใช้ "ตัวตรวจลายเซ็นของเว็บตัวจริง" (Web/server/utils/appgate.ts) ไม่ได้เขียนเลียนแบบไว้ที่นี่
// ลายเซ็นที่แอป (Java) สร้าง จึงถูกตรวจด้วยโค้ดเดียวกับที่รันบนเซิร์ฟเวอร์ สองฝั่งเพี้ยนจากกันเมื่อไหร่ข้อนี้ตก
const cookieOf = (req, name) => new RegExp('(?:^|;\\s*)' + name + '=([^;]*)').exec(req.headers.cookie || '')?.[1]
const gateFile = path.join(WEB, 'server', 'utils', 'appgate.ts')
let requireApp = null
if (fs.existsSync(gateFile)) {
  const cjs = ts.transpileModule(fs.readFileSync(gateFile, 'utf8'), {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
  }).outputText
  const mod = { exports: {} }
  const stubs = {
    createError: (o) => Object.assign(new Error(o.statusMessage), o),
    getRequestHeader: (ev, n) => ev.headers[n.toLowerCase()],
    setResponseHeader: (ev, n, v) => void (ev.out[n] = v),
    getCookie: (ev, n) => cookieOf(ev.req, n),
    SESSION_COOKIE: 'jmg_sess',
  }
  new Function('exports', 'require', 'module', ...Object.keys(stubs), cjs)(mod.exports, createRequire(import.meta.url), mod, ...Object.values(stubs))
  requireApp = mod.exports.requireApp
}

// กติกาคัดคีย์ของเว็บตัวจริง (shared/utils/tick-sync.ts) ให้เว็บจำลองคัดคีย์แบบเดียวกับของจริง
const tickFile = path.join(path.dirname(gateFile), '..', '..', 'shared', 'utils', 'tick-sync.ts')
let tickRules = null
if (fs.existsSync(tickFile)) {
  const cjs = ts.transpileModule(fs.readFileSync(tickFile, 'utf8'), {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
  }).outputText
  const mod = { exports: {} }
  new Function('exports', 'require', 'module', cjs)(mod.exports, createRequire(import.meta.url), mod)
  tickRules = mod.exports
}

/** ที่เก็บเครื่องหมายของเว็บจำลอง: ทำตัวเหมือน syncTicks() ใน Web/server/utils/ticks.ts */
function tickSync(store, username, j) {
  const clean = tickRules ? tickRules.cleanTickKeys : (l) => (Array.isArray(l) ? l.filter((k) => typeof k === 'string' && /^[a-z0-9][a-z0-9-]{0,63}$/.test(k)) : [])
  const on = clean(j.on)
  const off = clean(j.off).filter((k) => !on.includes(k))
  if (on.length + off.length > (tickRules ? tickRules.TICK_MAX_OPS : 1500)) return null
  const since = Math.max(0, Math.floor(Number(j.since) || 0))
  let u = store.get(username)
  if (!u) store.set(username, (u = { rev: 0, rows: new Map() }))
  if (on.length || off.length) {
    u.rev++
    const put = (k, st) => {
      const r = u.rows.get(k)
      if (!r) u.rows.set(k, { st, rev: u.rev })
      else { if (r.st !== st) r.rev = u.rev; r.st = st }
    }
    for (const k of on) put(k, 1)
    for (const k of off) put(k, 0)
  }
  const out = { rev: u.rev, full: since <= 0, on: [], off: [] }
  for (const [k, r] of u.rows) {
    if (since <= 0) { if (r.st === 1) out.on.push(k) } else if (r.rev > since) (r.st === 1 ? out.on : out.off).push(k)
  }
  return out
}

const pubJson = fs.readFileSync(path.join(SEED, 'hangzhou.json'), 'utf8')
const fullJson = fs.readFileSync(path.join(FULL, 'hangzhou.json'), 'utf8')
const SESS = { 'S-GUILD': { username: 'guildy', role: 'guild' }, 'S-ADMIN': { username: 'twofa', role: 'admin' } }

/** appDoor: มีประตูของแอปไหม · webDoor: ประตูของเว็บตอบไหม (ปิดไว้เพื่อพิสูจน์ว่าแอปไม่ได้แอบใช้ทางสำรอง) */
function mockServer({ appDoor, webDoor }) {
  let challengeLive = false
  const ticks = new Map()
  return http.createServer((req, res) => {
    let body = ''
    req.on('data', (d) => (body += d))
    req.on('end', () => {
      const send = (status, obj, cookies = [], extra = {}) => {
        let buf = Buffer.from(typeof obj === 'string' ? obj : JSON.stringify(obj))
        const h = { 'Content-Type': 'application/json', ...extra }
        if (cookies.length) h['Set-Cookie'] = cookies
        if (/gzip/.test(req.headers['accept-encoding'] || '')) {
          buf = zlib.gzipSync(buf)
          h['Content-Encoding'] = 'gzip'
        }
        res.writeHead(status, h)
        res.end(buf)
      }
      const err = (status, msg, extra) => send(status, { statusCode: status, statusMessage: msg, message: msg }, [], extra)
      const user = SESS[cookieOf(req, 'jmg_sess')] ?? null
      const urlPath = req.url.split('?')[0] // แอปขอภาษาอื่นด้วย ?lang= ต่อท้าย เส้นทางยังเป็นตัวเดิม
      const j = body ? JSON.parse(body) : {}
      if (req.method === 'GET' && req.url.startsWith('/api/app/city/') && appDoor === 'closed') {
        return err(503, 'ประตูของแอปยังไม่เปิดใช้', { 'x-jmg-app': '1' })
      }
      if (req.method === 'GET' && req.url.startsWith('/api/app/city/') && appDoor) {
        const ev = { method: 'GET', path: req.url, headers: req.headers, out: {}, req }
        try {
          requireApp(ev)
        } catch (e) {
          return err(e.statusCode || 500, e.statusMessage || 'พัง', ev.out)
        }
        if (urlPath !== '/api/app/city/hangzhou') return err(404, 'ไม่พบเมืองนี้', ev.out)
        return send(200, user ? fullJson : pubJson, [], ev.out)
      }
      if (req.method === 'POST' && urlPath === '/api/app/ticks' && appDoor === 'closed') {
        return err(503, 'ประตูของแอปยังไม่เปิดใช้', { 'x-jmg-app': '1' })
      }
      if (req.method === 'POST' && urlPath === '/api/app/ticks' && appDoor) {
        const ev = { method: 'POST', path: req.url, headers: req.headers, out: {}, req }
        try {
          requireApp(ev)
        } catch (e) {
          return err(e.statusCode || 500, e.statusMessage || 'พัง', ev.out)
        }
        if (!user) return err(401, 'กรุณาเข้าสู่ระบบ', ev.out)
        const out = tickSync(ticks, user.username, j)
        return out ? send(200, out, [], ev.out) : err(413, 'ส่งเครื่องหมายมากเกินไปในครั้งเดียว', ev.out)
      }
      if (req.method === 'POST' && urlPath === '/api/ticks') {
        if (!webDoor) return err(410, 'ทดสอบ: ประตูของเว็บถูกปิด')
        if (!user) return err(401, 'กรุณาเข้าสู่ระบบ')
        const out = tickSync(ticks, user.username, j)
        return out ? send(200, out) : err(413, 'ส่งเครื่องหมายมากเกินไปในครั้งเดียว')
      }
      if (req.method === 'GET' && req.url === '/api/auth/me') return send(200, { user, isGuild: !!user })
      if (req.method === 'GET' && req.url.startsWith('/api/city/') && !webDoor) return err(410, 'ทดสอบ: ประตูของเว็บถูกปิด')
      if (req.method === 'GET' && urlPath === '/api/city/hangzhou') return send(200, user ? fullJson : pubJson)
      if (req.method === 'GET' && req.url.startsWith('/api/city/')) return err(404, 'ไม่พบเมืองนี้')
      if (req.method === 'POST' && req.url === '/api/auth/logout') return send(200, { ok: true }, ['jmg_sess=; Max-Age=0; Path=/'])
      if (req.method === 'POST' && req.url === '/api/auth/login') {
        if (j.username === 'guildy' && j.password === 'pw1 "x"')
          return send(200, { ok: true, username: 'guildy', role: 'guild' }, ['jmg_sess=S-GUILD; Path=/; HttpOnly; SameSite=Lax'])
        if (j.username === 'twofa' && j.password === 'pw2') {
          challengeLive = true
          return send(200, { ok: false, twoFactor: 'verify', username: 'twofa' }, ['jmg_2fa=CH1; Path=/; HttpOnly'])
        }
        if (j.username === 'newadmin' && j.password === 'pw3')
          return send(200, { ok: false, twoFactor: 'setup', username: 'newadmin', secret: 'XXXX', qr: '<svg/>' }, ['jmg_2fa=CH2; Path=/; HttpOnly'])
        return err(401, 'ชื่อผู้ใช้หรือรหัสผ่านไม่ถูกต้อง')
      }
      if (req.method === 'POST' && req.url === '/api/auth/totp/verify') {
        if (!challengeLive || cookieOf(req, 'jmg_2fa') !== 'CH1') return err(401, 'หมดเวลายืนยันตัวตน กรุณาเข้าสู่ระบบใหม่')
        if (j.code !== '123456') return err(401, 'รหัสยืนยันไม่ถูกต้อง ดูรหัสใหม่ในแอปแล้วลองอีกครั้ง')
        challengeLive = false
        return send(200, { ok: true, username: 'twofa', role: 'admin' }, ['jmg_2fa=; Max-Age=0; Path=/', 'jmg_sess=S-ADMIN; Path=/; HttpOnly'])
      }
      err(404, 'ไม่มีหน้านี้')
    })
  })
}
async function withServer(opts, fn) {
  const server = mockServer(opts)
  await new Promise((r) => server.listen(0, '127.0.0.1', r))
  try {
    return await fn('http://127.0.0.1:' + server.address().port)
  } finally {
    server.close()
  }
}
function javaAsync(args) {
  return new Promise((resolve) => {
    const p = spawn(JAVA, ['-Dfile.encoding=UTF-8', '-cp', CLASSES, 'com.jomyutguide.walker.core.CoreTest', ...args])
    let out = ''
    p.stdout.on('data', (d) => (out += d))
    p.stderr.on('data', (d) => (out += d))
    p.on('close', (code) => resolve({ code, out }))
  })
}

// ③ ล็อกอิน (ทางของเว็บ ไม่มีกุญแจ)
const publicCount = String(JSON.parse(pubJson).exploration.gamePoints.points.length)
const apiOut = await withServer({ appDoor: false, webDoor: true }, (base) => javaAsync(['api', base, publicCount]))
if (apiOut.code !== 0) fail('ทดสอบล็อกอินล้ม\n' + apiOut.out)
console.log('③ ' + apiOut.out.trim())

// ④ ประตูของแอป
if (!requireApp) {
  console.log('④ ข้าม: ไม่มีซอร์สของเว็บในโฟลเดอร์นี้ (ตัวตรวจลายเซ็นฝั่งเซิร์ฟเวอร์อยู่ใน repo ของเว็บ)')
} else {
  const crypto = await import('node:crypto')
  const key = crypto.randomBytes(32)
  const sha = (t) => crypto.createHash('sha256').update(t, 'utf8').digest('hex')
  const signJs = (k, method, p, tsv, nonce, session) =>
    crypto.createHmac('sha256', k).update(['v1', method, p, tsv, nonce, sha(session)].join('\n'), 'utf8').digest('hex')
  const tryGate = (headers, p = '/api/app/city/hangzhou', cookie = '') => {
    const ev = { method: 'GET', path: p, headers, out: {}, req: { headers: { cookie } } }
    try {
      requireApp(ev)
      return 200
    } catch (e) {
      return e.statusCode || 500
    }
  }
  const good = (over = {}) => {
    const tsv = String(over.ts ?? Date.now())
    const nonce = over.nonce ?? crypto.randomBytes(12).toString('hex')
    const p = over.signPath ?? '/api/app/city/hangzhou'
    return { 'x-jmg-app': String(over.ver ?? 2), 'x-jmg-ts': tsv, 'x-jmg-nonce': nonce, 'x-jmg-sig': signJs(over.key ?? key, 'GET', p, tsv, nonce, over.session ?? '') }
  }
  const expect = (what, got, want) => {
    if (got !== want) fail('ประตูของแอป: ' + what + ' ได้ ' + got + ' ควรเป็น ' + want)
  }

  // ไม่ได้ตั้งกุญแจ = ต้องปิดประตู ห้ามปล่อยผ่าน
  delete process.env.NUXT_APP_KEY
  expect('ไม่ได้ตั้งกุญแจ', tryGate(good()), 503)
  process.env.NUXT_APP_KEY = 'c2hvcnQ='
  expect('กุญแจสั้นเกิน', tryGate(good()), 503)
  process.env.NUXT_APP_KEY = key.toString('base64')
  process.env.NUXT_APP_MIN = '2'

  expect('ไม่มีลายเซ็นเลย (แบบยิงจาก Postman)', tryGate({}), 401)
  expect('ลายเซ็นถูก', tryGate(good()), 200)
  expect('กุญแจผิด', tryGate(good({ key: crypto.randomBytes(32) })), 401)
  expect('เซ็นเส้นทางหนึ่งแล้วเอาไปขอเมืองอื่น', tryGate(good({ signPath: '/api/app/city/bianjing' })), 401)
  expect('เวลาเก่าเกิน 5 นาที', tryGate(good({ ts: Date.now() - 6 * 60_000 })), 401)
  expect('เวลาล่วงหน้าเกิน 5 นาที', tryGate(good({ ts: Date.now() + 6 * 60_000 })), 401)
  const once = good()
  expect('คำขอครั้งแรก', tryGate(once), 200)
  expect('ก๊อปคำขอเดิมไปยิงซ้ำ', tryGate(once), 401)
  expect('รุ่นแอปเก่ากว่าที่ยอมรับ', tryGate(good({ ver: 1 })), 426)
  const withSess = good({ session: 'S-GUILD' })
  expect('เซ็นคู่กับ session หนึ่งแล้วสลับ session', tryGate(withSess, '/api/app/city/hangzhou', 'jmg_sess=S-ADMIN'), 401)
  expect('เซ็นคู่กับ session ถูกตัว', tryGate(good({ session: 'S-GUILD' }), '/api/app/city/hangzhou', 'jmg_sess=S-GUILD'), 200)

  // แอป (Java) เซ็นเอง แล้วตัวตรวจของเว็บต้องรับ · ประตูของเว็บถูกปิดไว้ ถ้าแอปแอบใช้ทางสำรองข้อนี้ตก
  const door = await withServer({ appDoor: true, webDoor: false }, (base) => javaAsync(['appdoor', base, key.toString('base64'), publicCount]))
  if (door.code !== 0) fail('ทดสอบประตูของแอปล้ม\n' + door.out)
  // เว็บที่ยังไม่มีประตูของแอป (ยังไม่ deploy): แอปต้องตกไปใช้ทางของเว็บเอง
  const fb = await withServer({ appDoor: false, webDoor: true }, (base) => javaAsync(['appfallback', base, key.toString('base64'), publicCount]))
  if (fb.code !== 0) fail('ทดสอบทางสำรองล้ม\n' + fb.out)
  // เว็บมีประตูแล้วแต่ยังไม่ได้ตั้งกุญแจ (503): แอปต้องใช้ทางของเว็บได้เหมือนกัน
  const closed = await withServer({ appDoor: 'closed', webDoor: true }, (base) => javaAsync(['appfallback', base, key.toString('base64'), publicCount]))
  if (closed.code !== 0) fail('ทดสอบประตูที่ปิดอยู่ล้ม\n' + closed.out)
  console.log('④ ประตูของแอป: ตัวตรวจลายเซ็นของเว็บ 13 ข้อ · ' + door.out.trim() + ' · ' + fb.out.trim() + ' · ประตูปิด ' + closed.out.trim())
}

// ⑤ ซิงก์เครื่องหมายเก็บแล้วกับบัญชี ผ่านเครือข่ายจริงกับเว็บจำลอง (ตรรกะล้วนอยู่ในขั้น unit แล้ว)
{
  const crypto = await import('node:crypto')
  const key = crypto.randomBytes(32)
  const run = async (what, opts, args) => {
    const r = await withServer(opts, (base) => javaAsync(['ticks', base, ...args]))
    if (r.code !== 0) fail('ทดสอบซิงก์ล้ม (' + what + ')\n' + r.out)
    return r.out.trim()
  }
  const parts = []
  // แอปที่ไม่มีกุญแจ (build เอง) ใช้ทางของหน้าเว็บ
  parts.push('ทางของเว็บ ' + (await run('ไม่มีกุญแจ', { appDoor: false, webDoor: true }, ['-', 'web'])))
  if (requireApp) {
    process.env.NUXT_APP_KEY = key.toString('base64')
    process.env.NUXT_APP_MIN = '2'
    // ประตูของแอป: ทางของเว็บถูกปิดไว้ ถ้าแอปแอบใช้ทางนั้นจะล้ม
    parts.push('ประตูของแอป ' + (await run('ประตูของแอป', { appDoor: true, webDoor: false }, [key.toString('base64'), 'door'])))
    // เว็บที่ยังไม่มีประตูซิงก์ของแอป หรือประตูปิดอยู่ (503): ตกไปใช้ทางของเว็บ
    await run('เว็บยังไม่มีประตู', { appDoor: false, webDoor: true }, [key.toString('base64'), 'web'])
    await run('ประตูปิด', { appDoor: 'closed', webDoor: true }, [key.toString('base64'), 'web'])
    parts.push('ทางสำรอง 2 แบบ')
  }
  console.log('⑤ ซิงก์เครื่องหมาย: ' + parts.join(' · ') + (tickRules ? '' : ' (ไม่มีซอร์สของเว็บ ใช้กติกาคัดคีย์สำรอง)'))
  console.log('   ' + java(['tickbench']).trim())
}

console.log('APP-CHECK ผ่าน')
