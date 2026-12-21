# mediadock

TypeScript SDK for [MediaDock](https://github.com/IhaveBB/mediadock). ESM, modern browsers and Node 22+. Install the CI tarball with `npm install ./mediadock-0.2.0.tgz`.

```ts
import { createMediaDock } from 'mediadock'

const media = createMediaDock({
  endpoint: 'https://media.example.org',
  origins: ['https://images.example.org']
})
const source = 'https://images.example.org/photo.jpg'
media.url(source)
media.url(source, { width: 640, format: 'webp' })
media.metadata(source)
media.motion(source)
media.motion(source, 'https://images.example.org/paired.mov')
```

Use the matching optional peer dependency for each UI framework.

```ts
import { createMediaImage } from 'mediadock/vue' // or 'mediadock/react'
const MediaImage = createMediaImage(media)
```

Pass `src` and standard image attributes to MediaImage. Set `transform` to request a derivative. HTML width and height only affect layout. The adapters rewrite responsive srcset candidates. Use media.srcset for custom components.

```ts
import { rehypeMediaDock } from 'mediadock/markdown'
processor.use(rehypeMediaDock, media)
```

Run the plugin on the rendered HTML tree. It rewrites image src attributes outside pre and code elements. Keep the original Markdown for editing and export. The origins option is optional. Relative URLs, hosts excluded by an explicit list, data URLs and already proxied URLs pass through unchanged.

中文说明见[服务端文档](https://github.com/IhaveBB/mediadock/blob/main/README.zh-CN.md)。

### Vue 3

```vue
<script setup>
import { createMediaDock } from 'mediadock'
import { createMediaImage } from 'mediadock/vue'
const MediaImage = createMediaImage(createMediaDock({endpoint:'https://media.example.org'}))
</script>
<template><MediaImage src="https://images.example.org/1.jpg" alt="Sunset" /></template>
```

### React

```tsx
import { createMediaDock } from 'mediadock'
import { createMediaImage } from 'mediadock/react'
const MediaImage = createMediaImage(createMediaDock({ endpoint: 'https://media.example.org' }))
export default function Photo({src}: {src:string}) {
  return <MediaImage src={src} alt="" />
}
```

### Next.js server component with signed access

```tsx
import { createMediaDock } from 'mediadock'
import { signMediaUrl } from 'mediadock/server'

export const dynamic = 'force-dynamic'
export default async function Photo() {
  const media = createMediaDock({endpoint:'https://media.example.org'})
  const link = media.url('https://images.example.org/photo.jpg')
  const src = await signMediaUrl(link, process.env.MEDIA_SIGNING_KEY!, 3600)
  return <img src={src} alt="Sunset" />
}
```

Sign only trusted application content. Never send the secret to a browser. For compatible playback, sign `media.playback(photoUrl, optionalVideoUrl)` in the same way. Use `media.motion(photoUrl)` for the original video stream.
