# MediaDock TypeScript SDK

在页面渲染时，把公开图片、实况照片和视频的原始地址转换为 [MediaDock](https://github.com/IhaveBB/mediadock) 代理地址。SDK 负责生成链接，浏览器请求链接时，MediaDock 服务端才会下载或读取缓存。文章编辑、入库和导出都可以继续使用原始地址。

## 安装

```sh
npm install mediadock
```

SDK 使用 ES 模块，包含 TypeScript 类型声明，适用于现代浏览器和 Node.js 22 及以上版本。使用前先[部署服务端](https://github.com/IhaveBB/mediadock/blob/main/README.zh-CN.md)。下面以 `https://media.example.org` 为代理域名，以 `https://images.example.org` 为图床，服务端对应设置 `MEDIA_HOSTS=images.example.org`。

## 生成图片和实况链接

在项目中创建 `media.ts`，供页面和组件复用。

```ts
import { createMediaDock } from 'mediadock'

export const media = createMediaDock({
  endpoint: 'https://media.example.org',
  origins: ['https://images.example.org']
})
```

```ts
import { media } from './media'

const photo = 'https://images.example.org/photo.jpg'
const video = 'https://images.example.org/paired.mov'

const original = media.url(photo)
const thumbnail = media.url(photo, { width: 640, quality: 85, format: 'webp' })
const candidates = media.srcset(`${photo} 1x, https://images.example.org/photo-2x.jpg 2x`)
const metadataUrl = media.metadata(photo)
const originalVideo = media.motion(photo)
const playableVideo = media.playback(photo)
const pairedVideo = media.motion(photo, video)
```

| 用途 | 用法 |
| --- | --- |
| 显示原片 | `media.url(photo)` 保留原始文件，原链接的查询参数参与缓存，片段标识会被移除。 |
| 生成缩略图 | `width`、`height` 范围为 1 到 8192，指定单边时等比缩放。`quality` 为 1 到 100，`format` 可选 `jpeg`、`png`、`webp`。 |
| 响应式图片 | `media.srcset(value)` 逐项改写候选地址，保留 `1x`、`2x`、`640w` 等描述符。 |
| 读取元数据 | 用 `fetch(media.metadata(photo))` 请求 JSON，可查看文件大小、媒体类型和实况标记。 |
| 播放实况照片 | `media.motion(photo)` 获取原始视频流。`media.playback(photo)` 请求 H.264/AAC 兼容版本。静态照片缺少视频时，服务端返回 `NO_MOTION`。 |
| 已有配对视频 | `media.motion(photo, video)` 指向配套视频原文件。`media.playback(photo, video)` 为该视频生成兼容播放链接。视频来自其他图床时，也要放行对应域名。 |

`origins` 用于筛选允许改写的来源。省略时，所有符合条件的 HTTPS 来源都可被改写，传入空数组时全部保留原地址。相对路径、`data:`、非 HTTPS 来源、非默认端口、名单外的地址以及当前代理已生成的链接都会原样返回。服务端会独立检查访问权限。

## React

项目使用 React 18 或更高版本时，从 `mediadock/react` 导入组件工厂。

```tsx
import { createMediaImage } from 'mediadock/react'
import { media } from './media'

const MediaImage = createMediaImage(media)

export default function Photo({ src }: { src: string }) {
  return <MediaImage src={src} alt="海边日落" transform={{ width: 640 }} />
}
```

## Vue 3

项目使用 Vue 3.3 或更高的 3.x 版本时，从 `mediadock/vue` 导入组件工厂。

```vue
<script setup lang="ts">
import { createMediaImage } from 'mediadock/vue'
import { media } from './media'

const MediaImage = createMediaImage(media)
</script>

<template>
  <MediaImage
    src="https://images.example.org/photo.jpg"
    alt="海边日落"
    :transform="{ width: 640 }"
  />
</template>
```

两种组件都接受普通图片属性。HTML 的 `width` 和 `height` 控制布局，用 `transform` 指定实际输出尺寸。响应式图片在 React 中传 `srcSet`，在 Vue 中传 `srcset`。

## Markdown

在现有的 unified 流程中，把插件放在 Markdown 转换为 HTML 语法树之后、输出 HTML 之前。

```ts
import { rehypeMediaDock } from 'mediadock/markdown'
import { media } from './media'

processor.use(rehypeMediaDock, media)
```

插件处理 `img` 的 `src` 以及 `img`、`source` 的字符串类型 `srcSet`，跳过 `pre` 和 `code` 内的内容。

## Next.js 服务端签名

当 MediaDock 使用 `MEDIA_MODE=SIGNED` 时，在应用服务端和 MediaDock 服务端配置同一个至少 32 字节的随机密钥。以下 App Router 页面在请求时为应用选定的图片生成有效期一小时的链接。

```tsx
import { signMediaUrl } from 'mediadock/server'
import { media } from './media'

export const dynamic = 'force-dynamic'

export default async function Photo() {
  const secret = process.env.MEDIA_SIGNING_KEY
  if (!secret) throw new Error('缺少 MEDIA_SIGNING_KEY')

  const link = media.url('https://images.example.org/photo.jpg')
  const src = await signMediaUrl(link, secret, 3600)
  return <img src={src} alt="海边日落" />
}
```

只为可信内容签名，密钥仅供服务端使用。生成缩略图或兼容播放链接时，先调用 `media.url(photo, options)` 或 `media.playback(photo)`，再签名。反向代理需要保留签名时的完整路径、查询参数及其顺序。
