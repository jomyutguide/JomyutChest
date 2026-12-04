#!/usr/bin/env node
/**
 * สร้างไฟล์ APK ของแอป JomyutChest (เดินเก็บหีบ) (`npm run app:build` ใน Web/)
 *
 * ไม่ใช้ Gradle: เรียก aapt2 > javac > d8 > zipalign > apksigner ของ Android SDK ตรง ๆ
 * แอปเป็น Java ล้วน ไม่มีไลบรารีนอก จึงไม่ต้องโหลดอะไรจากเน็ตตอน build และได้ไฟล์เล็ก
 *
 * ลำดับ: ชุดเริ่มต้นจากเว็บจริง (ถ้ายังไม่มี หรือสั่ง --seed) > ตัวตรวจแกน > แปลงชุดเริ่มต้น > ประกอบ > เซ็น
 *   node App/tools/build.mjs            ใช้ชุดเริ่มต้นที่มีอยู่
 *   node App/tools/build.mjs --seed     ดึงชุดเริ่มต้นจากเว็บจริงใหม่ก่อน (ทำหลัง deploy ข้อมูลจุดชุดใหม่)
 *
 * 🔑 กุญแจเซ็นอยู่ที่ App/keystore/ (ไม่เข้า git) สร้างให้เองครั้งแรก
 *    ต้องสำรองไว้: กุญแจหายแล้ว APK รุ่นใหม่จะติดตั้งทับรุ่นเก่าไม่ได้ ผู้ใช้ต้องถอนแล้วลงใหม่ (ความคืบหน้าหาย)
 */
import crypto from 'node:crypto'
import fs from 'node:fs'
import path from 'node:path'
import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { ANDROID_JAR, BUILD_TOOLS, JAVA, JAVAC, JDK, KEYTOOL, tool, toolJar } from './sdk.mjs'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const APP = path.resolve(HERE, '..')
const BUILD = path.join(APP, 'build')
const KS_DIR = path.join(APP, 'keystore')
const KS = path.join(KS_DIR, 'release.jks')
const KS_PASS = path.join(KS_DIR, 'pass.txt')
const APP_SECRET = path.join(KS_DIR, 'app-secret.txt')
const SERVER_KEY = path.join(KS_DIR, 'server-key.txt')
const MIN_SDK = '24'
const TARGET_SDK = '34'
const version = JSON.parse(fs.readFileSync(path.join(APP, 'version.json'), 'utf8'))
const exe = process.platform === 'win32' ? '.exe' : ''

function run(label, cmd, args, opts = {}) {
  const r = spawnSync(cmd, args, { encoding: 'utf8', maxBuffer: 64 << 20, ...opts })
  if (r.status !== 0) {
    console.error(`🔴 ${label} ล้ม\n${r.stdout || ''}${r.stderr || ''}${r.error ? r.error.message : ''}`)
    console.log('APP-BUILD ตก')
    process.exit(1)
  }
  return r.stdout
}
function node(label, script, args = []) {
  const r = spawnSync(process.execPath, [path.join(HERE, script), ...args], { stdio: 'inherit' })
  if (r.status !== 0) {
    console.error(`🔴 ${label} ไม่ผ่าน`)
    console.log('APP-BUILD ตก')
    process.exit(1)
  }
}
function files(dir, ext) {
  const out = []
  if (!fs.existsSync(dir)) return out
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name)
    if (e.isDirectory()) out.push(...files(p, ext))
    else if (e.name.endsWith(ext)) out.push(p)
  }
  return out
}
function fresh(dir) {
  fs.rmSync(dir, { recursive: true, force: true })
  fs.mkdirSync(dir, { recursive: true })
  return dir
}

// ── 1. ชุดเริ่มต้น + ตัวตรวจ ──
const seedJson = path.join(BUILD, 'seed-json')
// ชุดเริ่มต้นที่ดึงไว้ก่อนแอปมีสามภาษา (ไม่มีไฟล์ .en.json) ใช้ไม่ได้แล้ว ดึงใหม่เอง
const seedReady = () => {
  if (!fs.existsSync(path.join(seedJson, 'order.txt'))) return false
  const first = fs.readFileSync(path.join(seedJson, 'order.txt'), 'utf8').split(',')[0]?.trim()
  return !!first && ['en', 'zh'].every((l) => fs.existsSync(path.join(seedJson, `${first}.${l}.json`)))
}
if (process.argv.includes('--seed') || !seedReady()) node('ดึงชุดเริ่มต้น', 'make-seed.mjs')
node('ตัวตรวจแกน', 'check.mjs') // คอมไพล์ build/jvm ให้ด้วย (ตัวแปลงชุดเริ่มต้นอยู่ในนั้น)

const assets = fresh(path.join(BUILD, 'assets'))
const ids = fs.readFileSync(path.join(seedJson, 'order.txt'), 'utf8').trim()
const seedOut = run('แปลงชุดเริ่มต้น', JAVA, [
  '-Dfile.encoding=UTF-8', '-cp', path.join(BUILD, 'jvm'), 'com.jomyutguide.walker.core.SeedTool',
  seedJson, assets, ids, // วางไฟล์ที่รากของ assets เท่านั้น: aapt2 บน Windows เขียนชื่อไฟล์ในโฟลเดอร์ย่อยด้วยเครื่องหมายทับกลับ แอปจะเปิดไม่เจอ
])
console.log(seedOut.trim())

// ── 2. ทรัพยากร ──
const resZip = path.join(BUILD, 'res.zip')
fs.rmSync(resZip, { force: true })
run('aapt2 compile', tool('aapt2'), ['compile', '--dir', path.join(APP, 'res'), '-o', resZip])
const gen = fresh(path.join(BUILD, 'gen'))
const baseApk = path.join(BUILD, 'base.apk')
run('aapt2 link', tool('aapt2'), [
  'link', '-o', baseApk, '-I', ANDROID_JAR, '--manifest', path.join(APP, 'AndroidManifest.xml'),
  '-A', assets, '--java', gen, '--min-sdk-version', MIN_SDK, '--target-sdk-version', TARGET_SDK,
  '--version-code', String(version.code), '--version-name', version.name, resZip,
])

// ── 2b. ค่าลับของแอป: ใช้เซ็นคำขอไปประตูของแอปบนเว็บ ──
// ไม่อยู่ในซอร์ส (ซอร์สเปิดบน GitHub ได้) อ่านจาก App/keystore/ แล้วสร้างคลาสลงโฟลเดอร์ build เท่านั้น
// คน build เองจากซอร์สจะได้ค่าลับสุ่มของตัวเอง เว็บไม่รู้จัก จึงใช้ได้แค่ทางสำรองที่เปิดให้ทุกคนอยู่แล้ว
if (!fs.existsSync(APP_SECRET)) {
  fs.mkdirSync(KS_DIR, { recursive: true })
  fs.writeFileSync(APP_SECRET, crypto.randomBytes(32).toString('base64'))
  console.log('🔑 สร้างค่าลับของแอปใหม่ที่ App/keystore/app-secret.txt (ไม่เข้า git) สำรองไว้คู่กับกุญแจเซ็น')
}
const appSecret = Buffer.from(fs.readFileSync(APP_SECRET, 'utf8').trim(), 'base64')
if (appSecret.length < 32) stop('ค่าลับของแอปใน App/keystore/app-secret.txt สั้นหรือเสีย')
{
  // แยกเป็นสองก้อนให้ไม่เห็นเป็นสตริงตรง ๆ ในไฟล์ (แค่กันตาเปล่า ไม่ใช่การเข้ารหัส)
  const mask = crypto.randomBytes(17)
  const mixed = Buffer.from(appSecret.map((b, i) => b ^ mask[(i * 7 + 3) % mask.length]))
  const arr = (buf) => [...buf].map((b) => (b > 127 ? b - 256 : b)).join(', ')
  const dir = path.join(gen, 'com', 'jomyutguide', 'walker')
  fs.mkdirSync(dir, { recursive: true })
  fs.writeFileSync(
    path.join(dir, 'BuildSecret.java'),
    [
      'package com.jomyutguide.walker;',
      '',
      '/** สร้างตอน build จาก App/keystore/app-secret.txt ห้ามแก้มือ ห้ามเข้า git */',
      'final class BuildSecret {',
      `    static final int VERSION = ${Number(version.code)};`,
      '',
      '    private BuildSecret() {',
      '    }',
      '',
      '    static byte[] get() {',
      `        byte[] a = {${arr(mixed)}};`,
      `        byte[] m = {${arr(mask)}};`,
      '        byte[] o = new byte[a.length];',
      '        for (int i = 0; i < a.length; i++) o[i] = (byte) (a[i] ^ m[(i * 7 + 3) % m.length]);',
      '        return o;',
      '    }',
      '}',
      '',
    ].join('\n'),
  )
}

// ── 3. คอมไพล์ กับ android.jar (API ที่ไม่มีบน Android จะฟ้องตรงนี้) ──
const classes = fresh(path.join(BUILD, 'classes'))
const sources = [...files(path.join(APP, 'src'), '.java'), ...files(gen, '.java')]
run('javac', JAVAC, [
  '-source', '8', '-target', '8', '-Xlint:-options', '-encoding', 'UTF-8',
  '-bootclasspath', [ANDROID_JAR, path.join(BUILD_TOOLS, 'core-lambda-stubs.jar')].join(path.delimiter),
  '-d', classes, ...sources,
])
const classesJar = path.join(BUILD, 'classes.jar')
fs.rmSync(classesJar, { force: true })
run('jar', path.join(JDK, 'bin', 'jar' + exe), ['cf', classesJar, '-C', classes, '.'])

// ── 4. dex ──
const dex = fresh(path.join(BUILD, 'dex'))
run('d8', JAVA, ['-cp', toolJar('d8'), 'com.android.tools.r8.D8', '--release', '--min-api', MIN_SDK, '--lib', ANDROID_JAR, '--output', dex, classesJar])

// ── 5. ประกอบ จัดแนว เซ็น ──
const unaligned = path.join(BUILD, 'unaligned.apk')
fs.copyFileSync(baseApk, unaligned)
run('ใส่ dex', tool('aapt'), ['add', unaligned, 'classes.dex'], { cwd: dex })
const aligned = path.join(BUILD, 'aligned.apk')
run('zipalign', tool('zipalign'), ['-f', '-p', '4', unaligned, aligned])

if (!fs.existsSync(KS)) {
  fs.mkdirSync(KS_DIR, { recursive: true })
  fs.writeFileSync(KS_PASS, crypto.randomBytes(24).toString('hex'))
  run('สร้างกุญแจเซ็น', KEYTOOL, [
    '-genkeypair', '-keystore', KS, '-storetype', 'PKCS12', '-storepass:file', KS_PASS, '-alias', 'jomyut',
    '-keyalg', 'RSA', '-keysize', '2048', '-validity', '12000', '-dname', 'CN=JomyutGuide',
  ])
  console.log('🔑 สร้างกุญแจเซ็นใหม่ที่ App/keystore/ (ไม่เข้า git) สำรองโฟลเดอร์นี้ไว้ด้วย')
}
const out = path.join(BUILD, `JomyutChest-${version.name}.apk`)
fs.rmSync(out, { force: true })
run('apksigner sign', JAVA, [
  '-jar', toolJar('apksigner'), 'sign', '--ks', KS, '--ks-pass', 'file:' + KS_PASS, '--ks-key-alias', 'jomyut', '--out', out, aligned,
])
run('apksigner verify', JAVA, ['-jar', toolJar('apksigner'), 'verify', '--min-sdk-version', MIN_SDK, out])
for (const f of [unaligned, aligned, baseApk, out + '.idsig']) fs.rmSync(f, { force: true })

// ── 5b. กุญแจฝั่งเซิร์ฟเวอร์ = HMAC(ค่าลับของแอป, ลายนิ้วมือใบรับรองที่เซ็น APK นี้) ──
// แอปคำนวณค่าเดียวกันตอนรันจากใบรับรองของตัวเอง APK ที่ถูกเซ็นใหม่ด้วยกุญแจอื่นจะได้ค่าไม่ตรง
const certs = run('apksigner print-certs', JAVA, ['-jar', toolJar('apksigner'), 'verify', '--print-certs', out])
const certDigest = /certificate SHA-256 digest: ([0-9a-f]{64})/i.exec(certs)?.[1]
if (!certDigest) stop('อ่านลายนิ้วมือใบรับรองของ APK ไม่ได้')
// ลายนิ้วมือนี้เปิดเผยได้ (ใส่ใน README ของ repo สาธารณะให้ผู้ใช้ตรวจไฟล์)
fs.writeFileSync(path.join(KS_DIR, 'cert-sha256.txt'), certDigest)
const serverKey = crypto.createHmac('sha256', appSecret).update(Buffer.from(certDigest, 'hex')).digest('base64')
fs.writeFileSync(
  SERVER_KEY,
  [
    '# ค่าที่ต้องตั้งในไฟล์ตั้งค่าของเซิร์ฟเวอร์เว็บ ให้ประตูของแอป /api/app/* ทำงาน ห้ามเข้า git ห้ามแปะในแชท',
    `NUXT_APP_KEY=${serverKey}`,
    '# เลขรุ่นต่ำสุดของแอปที่ยังยอมรับ เพิ่มเลขนี้เมื่ออยากตัดรุ่นเก่าออก',
    'NUXT_APP_MIN=1',
    '',
  ].join('\n'),
)

// ── 6. ตรวจของในไฟล์ แล้วสรุป ──
const listing = run('aapt list', tool('aapt'), ['list', out]).split(/\r?\n/)
const BACKSLASH = String.fromCharCode(92)
function stop(msg) {
  console.error('🔴 ' + msg)
  console.log('APP-BUILD ตก')
  process.exit(1)
}
if (listing.some((l) => l.includes(BACKSLASH))) stop('ชื่อไฟล์ใน APK มีเครื่องหมายทับกลับ แอปจะเปิดไฟล์นั้นไม่เจอ (assets ต้องไม่มีโฟลเดอร์ย่อย)')
for (const need of ['assets/cities.tsv', 'classes.dex', ...ids.split(',').flatMap((id) => [`assets/${id}.bin`, `assets/${id}.en.bin`, `assets/${id}.zh.bin`])]) {
  if (!listing.includes(need)) stop(`ใน APK ขาดไฟล์ ${need}`)
}
const badging = run('aapt2 dump', tool('aapt2'), ['dump', 'badging', out])
const pkg = /package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'/.exec(badging)
const perms = [...badging.matchAll(/uses-permission: name='android\.permission\.([^']+)'/g)].map((m) => m[1])
const kb = Math.round(fs.statSync(out).size / 1024)
console.log(`สิทธิ์ที่ขอ: ${perms.join(' ')}`)
console.log(`ลายนิ้วมือใบรับรองที่เซ็น (SHA-256 เปิดเผยได้ ใช้ให้ผู้ใช้ตรวจว่าเป็นไฟล์ของเราจริง): ${certDigest}`)
console.log('กุญแจฝั่งเซิร์ฟเวอร์ของประตูแอปอยู่ที่ App/keystore/server-key.txt (ตั้งบนเซิร์ฟเวอร์ครั้งเดียว ค่าไม่เปลี่ยนตราบใดที่กุญแจเซ็นกับค่าลับเดิม)')
console.log(`APP-BUILD ผ่าน ${pkg?.[1]} ${pkg?.[3]} (${pkg?.[2]}) ${kb} KB\n${out}`)
