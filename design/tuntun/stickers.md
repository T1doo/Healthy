# 豚豚动态表情包

4 套共 40 个动态表情，给 App 里的家庭群聊用。预览见 `stickers-overview.png`。

## 文件

- 位置：`app/src/main/assets/stickers/<套>/tuntun_<编号>.webp`
- 清单：`app/src/main/assets/stickers/stickers.json`，列出每套的名字、封面和每个表情的文件、文字说明（`label` 可做无障碍描述或搜索关键词）
- 格式：240×240 透明底动态 WebP，无限循环，20～24 帧，每帧 70～90 ms；平均每个约 156 KB，全部约 6.2 MB

| 套 | 目录 | 表情 |
| --- | --- | --- |
| 日常聊天 | `daily` | 好的、哈哈哈、哭哭、哼、啊？、谢谢、害羞、比心、在吗、拜拜 |
| 健康打卡 | `health` | 早起、刷牙、吃早饭、喝水去、吃药啦、运动、拉伸（脚踝缠绷带）、吃水果、晒太阳、早睡 |
| 节日问候 | `festival` | 新年快乐、拜年啦、恭喜发财、元宵快乐、端午安康、母亲节快乐、中秋快乐、生日快乐、圣诞快乐、冬至快乐 |
| 家人互动 | `family` | 抱抱、想你了、爱你、么么哒、吃饭了吗、辛苦啦、注意身体、早安、晚安、等你回家 |

只有节日祝福和少数需要说清意思的表情带字（底部大字，字体站酷庆科黄油体，SIL OFL 开源可商用，已经画进图里，App 不用带字体）。

## 在 App 里显示

- Android 9（API 28）及以上可以直接用 `ImageDecoder` / `AnimatedImageDrawable` 播放动态 WebP。
- 用 Coil 的话加 `coil-gif`，注册 `ImageDecoderDecoder.Factory()`：API 28+ 会动，API 26～27 只显示第一帧（minSdk 26，这两个版本的手机很少，可以接受）。
- 从 assets 读取：`file:///android_asset/stickers/daily/tuntun_a01_ok.webp`。
- 透明底，浅色、深色聊天背景都检查过，不会有白边或灰雾。

## 怎么做出来的

每个表情先用 Codex 的 `$imagegen` 画一张高清静帧（以 `tuntun_reference.png` 为参考图，保证形象一致，直接出透明底），再用代码加动作（点头、走路、心跳、跳起来、伸懒腰等）和飘动的小元素（爱心、星星、彩纸、Zzz、问号等），最后导出动态 WebP。Codex 内置的生图工具目前不能直接输出动图。
