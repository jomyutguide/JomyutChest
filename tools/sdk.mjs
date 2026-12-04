/**
 * ที่อยู่ของ JDK กับ Android SDK บนเครื่อง ใช้ร่วมกันทุกสคริปต์ใน App/tools
 * เครื่องนี้ไม่ได้ตั้ง JAVA_HOME / ANDROID_HOME จึงมีค่าตั้งต้นของเครื่องเจ้าของไว้ให้ ตั้งตัวแปรแล้วจะใช้ค่าที่ตั้งก่อน
 */
import fs from 'node:fs'
import path from 'node:path'

const exe = process.platform === 'win32' ? '.exe' : ''

function pick(label, candidates, probe) {
  for (const c of candidates) {
    if (c && fs.existsSync(path.join(c, probe))) return c
  }
  console.error(`🔴 หา ${label} ไม่เจอ ลองตั้งตัวแปรสภาพแวดล้อมให้ชี้ไปที่โฟลเดอร์ของมัน\n   ที่ลองแล้ว: ${candidates.filter(Boolean).join(' , ')}`)
  process.exit(1)
}

function newest(dir) {
  if (!fs.existsSync(dir)) return []
  return fs
    .readdirSync(dir)
    .sort((a, b) => b.localeCompare(a, undefined, { numeric: true }))
    .map((n) => path.join(dir, n))
}

export const JDK = pick(
  'JDK',
  [process.env.JAVA_HOME, ...newest('C:/Program Files/Android/openjdk'), ...newest('C:/Program Files/Java'), ...newest('C:/Program Files/Eclipse Adoptium')],
  `bin/javac${exe}`,
)
export const JAVA = path.join(JDK, 'bin', `java${exe}`)
export const JAVAC = path.join(JDK, 'bin', `javac${exe}`)
export const KEYTOOL = path.join(JDK, 'bin', `keytool${exe}`)

export const SDK = pick(
  'Android SDK',
  [
    process.env.ANDROID_HOME,
    process.env.ANDROID_SDK_ROOT,
    'C:/Program Files (x86)/Android/android-sdk',
    process.env.LOCALAPPDATA && path.join(process.env.LOCALAPPDATA, 'Android', 'Sdk'),
  ],
  'platform-tools',
)
export const BUILD_TOOLS = pick('Android build-tools', newest(path.join(SDK, 'build-tools')), `aapt2${exe}`)
/** แพลตฟอร์มที่ใช้คอมไพล์ ตรงกับ targetSdk ของแอป */
export const PLATFORM = 34
export const ANDROID_JAR = path.join(SDK, 'platforms', `android-${PLATFORM}`, 'android.jar')
if (!fs.existsSync(ANDROID_JAR)) {
  console.error(`🔴 ไม่มี ${ANDROID_JAR} ติดตั้ง platform android-${PLATFORM} ก่อน`)
  process.exit(1)
}
export const ADB = path.join(SDK, 'platform-tools', `adb${exe}`)
export const tool = (name) => path.join(BUILD_TOOLS, name + exe)
export const toolJar = (name) => path.join(BUILD_TOOLS, 'lib', name + '.jar')
