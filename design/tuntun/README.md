# 豚豚插画素材

豚豚是 App 的原创水豚吉祥物，3D 盲盒风。全部由 Codex 的 `$imagegen` 技能（内置 image_gen 生图工具）生成：先定一张标准形象 `tuntun_reference.png`，之后每张都带着它当参考图来画，保证形象一致；生图时直接要透明底，再去掉边缘的浅雾、统一裁成正方形。全套预览见 `overview.png`。

## App 里直接用的贴纸

位置：`app/src/main/res/drawable-nodpi/`，1024×1024 透明 WebP（每张约 150 KB，同尺寸 PNG 要 870 KB；minSdk 26 完全支持），角色居中、四周留 5% 边距（`tuntun_peek` 和 `tuntun_bust` 底边贴着图片下沿）。生图工具原图是 1254×1254，角色本身约 800×1200 像素。

| 资源名 | 场景 | 建议用途 |
| --- | --- | --- |
| `tuntun_standard` | 标准形象 | 默认形象、关于页 |
| `tuntun_hello` | 挥手打招呼 | AI 助手开场、入门指南 |
| `tuntun_wakeup` | 起床伸懒腰 | 起床打卡 |
| `tuntun_brush` | 刷牙洗漱 | 洗漱打卡 |
| `tuntun_drink` | 喝水 | 喝水打卡、喝水提醒 |
| `tuntun_eat` | 吃饭 | 饮食打卡 |
| `tuntun_medicine` | 按时吃药 | 用药提醒 |
| `tuntun_exercise` | 举哑铃 | 运动打卡 |
| `tuntun_rehab` | 脚踝康复（缠着绷带勾脚） | 康复训练页 |
| `tuntun_reminder` | 举着闹钟提醒 | 通知、待办提醒 |
| `tuntun_cheer` | 打卡完成欢呼 | 当天全部打卡完成 |
| `tuntun_love` | 抱着爱心 | 点赞、家人互动 |
| `tuntun_think` | 托腮思考 | AI 助手思考中 |
| `tuntun_peek` | 探头 | 页面或卡片边缘的点缀；底边是平的，贴着卡片上沿放 |
| `tuntun_goodnight` | 晚安 | 晚间问候、睡前提醒 |
| `tuntun_sleep` | 盖着小被子睡觉 | 睡眠打卡、夜间空状态 |
| `tuntun_bust` | 半身像 | 聊天头像（适合圆形裁切） |

Compose 里这样用：`Image(painterResource(R.drawable.tuntun_drink), contentDescription = "豚豚在喝水")`。

## App 图标

- `mipmap-{mdpi…xxxhdpi}/ic_launcher_tuntun_foreground.png`：自适应图标前景层（108dp 画布，各密度）。用的是标准形象放大，头和小手在可见区域内，嫩芽在安全区内。
- `mipmap-{mdpi…xxxhdpi}/ic_launcher_tuntun_monochrome.png`：Android 13 主题图标的单色层（剪影，眼睛、鼻子、嘴镂空）。
- 背景推荐浅薄荷绿竖向渐变 `#ECF7E4` → `#CDEAC0`；备选奶油色 `#FFF3D6` → `#FFE0B0`（和现在的图标背景一样）。
- `design/tuntun/icon/`：完整图标 1024×1024（薄荷绿、奶油色两版）和 Play 商店用的 512×512。

## 以后再画新动作时的形象规则

- 画风：3D 盲盒公仔风，哑光柔软的绒毛质感、柔和的棚拍光，不要扁平矢量风。
- 一眼看得出是水豚：宽大的深色口鼻、深棕色鼻子、长在头顶两侧的小耳朵、焦糖色毛、奶油色肚皮、梨形身材、小短手。
- 头顶只有一株两片叶子的小嫩芽，不放水果、帽子等别的东西；水果只能拿在手里当道具。
- 五官必须跟着头的朝向走：正脸时两只眼睛对称；只能有一张嘴，长在鼻子下面。扁平版就出过「头朝左、嘴画在脸中间、鼻子下还多一张嘴」的错。
- 透明底，不要地面、阴影，也不要光晕或薄雾（放在深色背景上会显出一圈灰雾）。
- 生成时用 `$imagegen`，把 `tuntun_reference.png` 作为参考图一起发，提示词模板见 `prompts/`。
