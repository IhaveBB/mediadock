# mediadock

TypeScript SDK for [MediaDock](https://github.com/IhaveBB/mediadock). ESM, modern browsers and Node 22+. Install the CI tarball with `npm install ./mediadock-0.1.0.tgz`.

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

Run the plugin on the rendered HTML tree. It rewrites image src attributes outside pre and code elements. Keep the original Markdown for editing and export. Relative URLs, unlisted origins, data URLs and already proxied URLs pass through unchanged.

中文说明见[服务端文档](https://github.com/IhaveBB/mediadock/blob/main/README.zh-CN.md)。
