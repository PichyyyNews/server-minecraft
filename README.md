# Server Minecraft

โปรเจกต์ Minecraft server/mod สำหรับ Minecraft 1.21.1 บน NeoForge โดยเน้นระบบต่อสู้แบบ action combat, active skill และ visual effect ที่ทำงานร่วมกับ Epic Fight codebase

โปรเจกต์นี้เป็นงานพัฒนาส่วนตัวของ `PichyyyNews` ชื่อ repo และเอกสารใช้ชื่อ **Server Minecraft** เพื่อแยกจากโปรเจกต์ต้นฉบับ

Repository: <https://github.com/PichyyyNews/server-minecraft>

## ความสามารถหลัก

- ระบบต่อสู้และ animation ของ Epic Fight
- Active skill และ server-side damage/collision
- BBModel VFX ที่มี lifecycle ชัดเจน พร้อมคำสั่ง start/stop
- Photon bridge แบบ optional สำหรับ trail, beam และ particle ที่ซับซ้อนขึ้น
- Fallback กลับไปใช้ BBModel ได้เมื่อไม่ได้ติดตั้ง Photon
- Awakened Cleric skills เช่น
  - Bloodborne Blade
  - Bloodmoon Combo
  - Divine Revelation
  - Orbs of Benediction
  - Cruciform Judgment
  - Bell of Absolution
  - Divine Cathedral
- Bell ที่มี visual anchor แยกจาก hitbox, ตีซ้ำได้ตามช่วงเวลา, กระจาย damage ใน AOE และมอบ shield ตอนจบ
- Orbs of Benediction ที่เก็บได้จริง: ผู้เล่นจะได้รับการ heal และ orb จะถูกลบหลังเก็บ

## เวอร์ชันที่ใช้

| รายการ | เวอร์ชัน |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.234 |
| Java | 21 |
| Branch หลัก | `1.21.1` |

## สิ่งที่ต้องติดตั้ง

- JDK 21
- Git
- Minecraft/NeoForge 1.21.1 สำหรับทดสอบจริง
- Photon 2 เฉพาะกรณีที่ต้องการใช้ Photon VFX

Photon เป็น dependency เสริม ไม่จำเป็นต่อการ build หรือเปิดเกม ระบบจะใช้ native BBModel renderer เมื่อ Photon ไม่พร้อมใช้งาน

## Build

บน Windows:

```powershell
.\gradlew.bat build --no-daemon --console=plain
```

บน Linux/macOS:

```bash
./gradlew build --no-daemon --console=plain
```

ไฟล์ mod ที่ build แล้วจะอยู่ใน:

```text
build/libs/
```

## รันทดสอบในเครื่องพัฒนา

เปิด client:

```powershell
.\gradlew.bat runClient --no-daemon --console=plain
```

เปิด dedicated server สำหรับทดสอบ:

```powershell
.\gradlew.bat runServer --no-daemon --console=plain
```

ไฟล์โลกและ log ของ dev run จะอยู่ในโฟลเดอร์ `run/`

## โครงสร้างสำคัญ

```text
src/main/java/yesman/epicfight/
├─ world/activeskill/       logic ของ active skill และ VFX lifecycle
├─ world/entity/            entity สำหรับ collision/hitbox ฝั่ง server
├─ network/                 packet ระหว่าง server และ client
├─ client/renderer/bbmodel/ renderer สำหรับ BBModel
└─ client/renderer/photon/  bridge ของ Photon แบบ optional

src/main/resources/
├─ assets/epicfight/        model, animation, texture และ resource ของ mod
└─ META-INF/                metadata ของ NeoForge mod
```

## แนวทางแก้ VFX

หลักการของ visual skill ในโปรเจกต์นี้คือ:

1. Server เป็นผู้ควบคุม skill, damage, collision และเวลาเริ่ม/หยุด
2. Client เป็นผู้ render effect เท่านั้น
3. ทุก effect ใช้ `effectKey` เพื่อป้องกัน effect ซ้อนและสั่งหยุดได้แน่นอน
4. Visual anchor ต้องไม่ถูกใช้เป็น hitbox โดยตรง
5. Photon ใช้ได้เฉพาะฝั่ง client และต้องมี native fallback เสมอ

ไฟล์ reference ภายนอก เช่นโฟลเดอร์ RPG skill effect ใช้สำหรับดูต้นฉบับเท่านั้น ไม่ใช่ dependency ของ repo นี้

## ตรวจสอบก่อนส่งงาน

```powershell
.\gradlew.bat build --no-daemon --console=plain
```

จากนั้นควรทดสอบในเกมอย่างน้อย:

- Bloodborne Blade ไม่จมพื้นเมื่อผู้เล่นหันหลายทิศทาง
- Bell ตีได้, ไม่เกิดซ้อน, มี AOE และหายตาม lifecycle
- Divine Revelation เคลื่อนต่อเนื่องจนสุดระยะ
- Cruciform Judgment ระเบิดเมื่อชนเป้าหมายหรือถึงระยะสูงสุด
- Orbs of Benediction เก็บแล้ว heal และหายจริง
- เปิดเกมได้ทั้งแบบมีและไม่มี Photon

## การแก้ไขและ contribution

- สร้าง branch จาก `1.21.1`
- แก้เฉพาะไฟล์ที่เกี่ยวข้องกับงาน
- รัน build ก่อน commit
- อย่า commit ไฟล์จาก `run/`, log, crash report หรือไฟล์ generated ที่ไม่จำเป็น
- อธิบายผลทดสอบใน commit หรือ pull request

## License และที่มา

โปรเจกต์นี้พัฒนาต่อยอดจากโค้ดของ Epic Fight และอาจมีโค้ดหรือ asset ที่มีเงื่อนไขการใช้งานต่างกัน

- อ่าน [LICENSE](LICENSE) สำหรับเงื่อนไขของโค้ด
- อ่าน [LICENSE-ASSETS](LICENSE-ASSETS) สำหรับเงื่อนไขของ asset
- ตรวจสอบ attribution ของไฟล์ที่นำมาจากโปรเจกต์ต้นฉบับก่อนแจกจ่าย

สำหรับปัญหาเฉพาะของโปรเจกต์นี้ ให้เปิด issue ที่ <https://github.com/PichyyyNews/server-minecraft/issues>
