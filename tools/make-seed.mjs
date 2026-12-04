#!/usr/bin/env node
/**
 * ดึง "ชุดที่คนทั่วไปเห็น" ของทุกเมืองจากเว็บจริง มาเป็นชุดเริ่มต้นของแอป
 *
 * 🔒 ทำไมดึงจากเว็บจริง ไม่อ่านจาก Web/data ตรง ๆ
 *    ไฟล์ใน Web/data มีจุดครบทุกจุด ถ้าเอาไปใส่ APK เท่ากับปลดล็อกสมาชิกกิลด์ให้ทุกคน
 *    เว็บจริงแบบไม่ล็อกอินส่งมาเท่าที่คนทั่วไปมีสิทธิ์ ชุดเริ่มต้นจึงไม่มีทางเกินสิทธิ์
 *    ตัวตรวจข้างล่างหยุดทันทีถ้าคำตอบดูเหมือนชุดของสมาชิก
 *
 * ยิงทีละเมือง เมืองละสามภาษา (ไทย อังกฤษ จีน) เว้น 700 มิลลิวินาทีต่อครั้ง (เพดานของเว็บ 50 ครั้งต่อ 10 วินาที) รวมราว 1 นาที
 * ใช้: node App/tools/make-seed.mjs [--base https://jomyutguide.com]
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const APP = path.resolve(HERE, '..')
const WEB = path.resolve(APP, '..', 'Web')
const OUT = path.join(APP, 'build', 'seed-json')
const argv = process.argv.slice(2)
const baseAt = argv.indexOf('--base')
const BASE = baseAt >= 0 ? argv[baseAt + 1] : 'https://jomyutguide.com'
const UA = 'JomyutGuideApp/1.0 (seed)'
const LANGS = ['th', 'en', 'zh']
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

// รายชื่อเมือง: ใน repo หลักอ่านจากข้อมูลของเว็บ · ใน repo สาธารณะของแอป (ไม่มีโฟลเดอร์ Web) อ่านจาก tools/cities.txt
const hasWeb = fs.existsSync(path.join(WEB, 'data', 'cities.json'))
const cities = hasWeb
  ? JSON.parse(fs.readFileSync(path.join(WEB, 'data', 'cities.json'), 'utf8')).cities
  : fs.readFileSync(path.join(HERE, 'cities.txt'), 'utf8').split(/[\s,]+/).filter(Boolean).map((id) => ({ id }))
fs.mkdirSync(OUT, { recursive: true })
for (const f of fs.readdirSync(OUT)) fs.rmSync(path.join(OUT, f))

const kept = []
let total = 0
let shown = 0
const problems = []
for (const c of cities) {
  if (hasWeb) {
    const local = path.join(WEB, 'data', `${c.id}.json`)
    if (!fs.existsSync(local)) continue
    if (!JSON.parse(fs.readFileSync(local, 'utf8')).exploration?.gamePoints) continue // เมืองที่ยังไม่มีชุดพิกัด
  }

  // 🌏 สามภาษาชุดเดียวกับเว็บ (เจ้าของสั่ง 4 ธ.ค. 2026 ให้แอปเลือกภาษาได้เหมือนเว็บ): เว็บแปลข้อความให้ตาม ?lang= หลังตัดสิทธิ์แล้ว
  //    ไทย = <เมือง>.json · อังกฤษ = <เมือง>.en.json · จีน = <เมือง>.zh.json ทุกภาษาต้องผ่านตัวตรวจสิทธิ์ชุดเดียวกัน
  let thCount = -1
  let skip = false
  for (const lang of LANGS) {
    const res = await fetch(`${BASE}/api/city/${c.id}${lang === 'th' ? '' : '?lang=' + lang}`, { headers: { 'User-Agent': UA, Accept: 'application/json' } })
    await sleep(700)
    if (res.status === 404) {
      console.log(`ข้าม ${c.id}: เว็บจริงยังไม่มีเมืองนี้`)
      skip = true
      break
    }
    if (!res.ok) {
      problems.push(`${c.id} (${lang}): เว็บตอบ ${res.status}`)
      skip = true
      break
    }
    const j = await res.json()
    const gp = j.exploration?.gamePoints
    if (!gp?.points) {
      console.log(`ข้าม ${c.id}: เว็บจริงยังไม่มีชุดพิกัด`)
      skip = true
      break
    }

    // ── ต้องเป็นชุดสาธารณะจริง ๆ ──
    if (j.isMember || j.isGuild) problems.push(`${c.id} (${lang}): คำตอบเป็นของสมาชิก`)
    if (gp.points.some((p) => p.event)) problems.push(`${c.id} (${lang}): มีเนื้อหาเหตุการณ์ลับติดมา`)
    if (!(gp.hiddenCount > 0) && gp.points.length >= gp.total) problems.push(`${c.id} (${lang}): ได้จุดครบทั้งเมือง ไม่ใช่ชุดสาธารณะ`)
    // ภาษาอื่นต้องได้จุดชุดเดียวกับไทยทุกจุด (สิทธิ์ไม่ขึ้นกับภาษา)
    if (lang === 'th') thCount = gp.points.length
    else if (gp.points.length !== thCount) problems.push(`${c.id} (${lang}): จำนวนจุดต่างจากชุดไทย ${gp.points.length} กับ ${thCount}`)

    // เก็บเฉพาะส่วนที่แอปใช้ (ชื่อเมือง จุด และวิธีทำของจุดที่เว็บเปิดให้ทุกคนอยู่แล้ว) ชื่อเก็บครบสามภาษา แอปเลือกเองตามภาษา
    const ex = j.exploration
    const names = (o) => ({ nameTh: o.nameTh, nameThServer: o.nameThServer, nameEn: o.nameEn, nameEnOurs: o.nameEnOurs, nameZh: o.nameZh })
    const slim = {
      id: j.id,
      ...names(j),
      isMember: false,
      isGuild: false,
      exploration: {
        puzzles: ex.puzzles ?? [],
        chests: ex.chests ?? [],
        bosses: (ex.bosses ?? []).map((b) => ({ id: b.id, ...names(b) })),
        puzzleKinds: ex.puzzleKinds ?? [],
        gamePoints: gp,
        // จุดเก็บของสะสมประจำแมพ (โหมดที่สองของแอป) เว็บเปิดให้ทุกคนอยู่แล้ว เก็บเฉพาะช่องที่แอปใช้
        ...(ex.collect?.points?.length
          ? {
              collect: {
                ...names(ex.collect),
                exchange: ex.collect.exchange,
                tip: ex.collect.tip,
                walk: ex.collect.walk,
                points: ex.collect.points,
              },
            }
          : {}),
      },
    }
    fs.writeFileSync(path.join(OUT, `${c.id}${lang === 'th' ? '' : '.' + lang}.json`), JSON.stringify(slim))
    if (lang === 'th') {
      total += gp.total
      shown += gp.points.length
      console.log(`${c.id.padEnd(16)} ${String(gp.points.length).padStart(4)} / ${gp.total}`)
    }
  }
  if (skip) {
    for (const lang of LANGS) fs.rmSync(path.join(OUT, `${c.id}${lang === 'th' ? '' : '.' + lang}.json`), { force: true })
    continue
  }
  kept.push(c.id)
}

if (problems.length) {
  console.error('\n🔴 หยุด: ชุดเริ่มต้นไม่ผ่านตัวตรวจสิทธิ์')
  for (const p of problems) console.error('  - ' + p)
  process.exit(1)
}
if (!kept.length) {
  console.error('🔴 ไม่ได้เมืองไหนเลย')
  process.exit(1)
}
fs.writeFileSync(path.join(OUT, 'order.txt'), kept.join(','))
console.log(`\nSEED-JSON ${kept.length} เมือง ${LANGS.length} ภาษา ${shown} จุดจากทั้งหมด ${total} (${Math.round((shown / total) * 100)}%)`)
