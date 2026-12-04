# รายงานปัญหาความปลอดภัย

ขอบคุณที่ช่วยตรวจ ถ้าเจอจุดที่คิดว่าเป็นช่องโหว่ของแอปหรือของเว็บ jomyutguide.com

- ส่งอีเมลมาที่ jomyutguide@gmail.com หัวเรื่องขึ้นต้นด้วย `[security]`
- เล่าว่าเจออะไร ทำซ้ำอย่างไร กระทบอะไร ถ้ามีตัวอย่างคำขอหรือโค้ดสั้น ๆ จะช่วยได้มาก
- ขออย่าเปิดเป็น issue สาธารณะจนกว่าจะแก้เสร็จ เราจะตอบกลับภายใน 7 วัน

## ขอบเขต

อยู่ในขอบเขต
- แอปทำสิ่งที่ README บอกว่าไม่ทำ (อ่านจอแอปอื่น ส่งข้อมูลไปที่อื่น เก็บรหัสผ่าน)
- ทางที่ทำให้บัญชีหนึ่งเห็นข้อมูลเกินสิทธิ์ของตัวเองผ่านแอปหรือผ่านประตูของแอปบนเว็บ
- ทางที่ทำให้คำขอที่ไม่ได้เซ็น หรือเซ็นผิด ผ่านประตูของแอปได้
- ค่าลับใด ๆ ที่หลุดเข้ามาใน repo นี้

ไม่อยู่ในขอบเขต
- การแกะไฟล์ APK เพื่อเอากุญแจเซ็นคำขอ เรารู้ว่าทำได้และบอกไว้ใน README แล้ว สิทธิ์จริงคุมที่เว็บด้วยบัญชี
- การที่สมาชิกจดข้อมูลที่ตัวเองมีสิทธิ์เห็นอยู่แล้ว
- การยิงถล่มให้เว็บล่ม กรุณาอย่าทดสอบแบบนี้กับเว็บจริง

## สิ่งที่ขอไม่ให้ทำ

- อย่าเข้าถึงบัญชีหรือข้อมูลของคนอื่น ใช้บัญชีของตัวเองทดสอบ
- อย่าทดสอบด้วยปริมาณคำขอที่กระทบผู้ใช้คนอื่น

---

# Reporting security issues (English)

Thank you for helping us check. If you find something you believe is a vulnerability in the app or in the jomyutguide.com website

- Email jomyutguide@gmail.com with a subject starting with `[security]`
- Tell us what you found, how to reproduce it, and what it affects. A short sample request or code snippet helps a lot
- Please do not open a public issue until it is fixed. We will reply within 7 days

## Scope

In scope
- The app doing something the README says it does not do (reading other apps' screens, sending data elsewhere, storing the password)
- Any way for an account to see data beyond its own access, through the app or through the app's door on the website
- Any way for an unsigned or wrongly signed request to pass the app's door
- Any secret value that has leaked into this repo

Out of scope
- Taking the APK apart to extract the request signing key. We know this is possible and say so in the README. Real access is controlled on the website by the account
- A member writing down data they already have access to
- Flooding the website to take it down. Please do not test this on the live site

## Please do not

- Access other people's accounts or data. Use your own account for testing
- Test with a volume of requests that affects other users
