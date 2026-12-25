# MediaDock

MediaDock 给博客、相册和 Markdown 站点提供图片与视频中转。文章里保存图床原链接，页面渲染时由 SDK 生成代理地址。第一次访问时服务端下载原片，之后从磁盘缓存读取。同一张照片的缩略图、元数据和实况视频共用这份原片。

[安装 TypeScript SDK](sdk/README.md) · [部署与运维手册](README.zh-CN.md) · [npm 包](https://www.npmjs.com/package/mediadock) · [BBPAD 接入示例](#接入-bbpad)

## 启动服务

在仓库根目录执行以下命令。将 `images.example.org` 换成你的公开图床域名。多个域名用英文逗号分隔，只填小写主机名。

```sh
export MEDIA_HOSTS=images.example.org,video.example.org
export MEDIA_ADMIN_TOKEN="$(openssl rand -hex 32)"
docker compose up --build -d
```

打开 <http://127.0.0.1:8080/>，使用刚生成的管理令牌登录控制台。在「缓存预热」中填入一张真实图片的 HTTPS 地址，确认服务端能下载原片。控制台支持中文和英文，可查看缓存命中情况、复制代理链接、调整容量和清理缓存。

默认只监听宿主机的回环地址。供其他设备访问时，把独立的 HTTPS 域名反向代理到该端口。下文使用 `https://media.example.org` 作为示例，单独测试 SDK 时可换成 `http://127.0.0.1:8080`。

## 在页面里使用

在前端项目中安装 [mediadock](https://www.npmjs.com/package/mediadock)。只使用 URL 生成功能时，无需安装 React 或 Vue。

```sh
npm install mediadock
```

```ts
import { createMediaDock } from 'mediadock'

const media = createMediaDock({
  endpoint: 'https://media.example.org',
  origins: ['https://images.example.org']
})

const photo = 'https://images.example.org/album/morning.jpg'
const original = media.url(photo)
const thumbnail = media.url(photo, { width: 640, format: 'webp' })
```

把 `thumbnail` 用作列表图片的 `src`，点击预览时加载 `original`。默认请求保留原始尺寸、EXIF 和内嵌视频。只有传入处理参数时，服务端才生成派生图。React、Vue、Markdown、实况照片和服务端签名的完整示例见 [SDK 使用说明](sdk/README.md)。

## 接入 BBPAD

BBPAD 前端已经引入 npm 包，代理和图床都需要 HTTPS 地址。服务端设置 `MEDIA_HOSTS=images.example.org` 后，给 BBPAD 前端设置以下构建变量。

```dotenv
NEXT_PUBLIC_MEDIADOCK_ENABLED=true
NEXT_PUBLIC_MEDIADOCK_ENDPOINT=https://media.example.org
NEXT_PUBLIC_MEDIADOCK_ORIGINS=https://images.example.org
```

本地修改 `.env.local` 后重启开发服务，线上重新构建并部署前端镜像。打开含图文章，检查请求路径是否以 `/v1/file/` 开头。若仍在访问原图床，核对图片的实际来源与 `NEXT_PUBLIC_MEDIADOCK_ORIGINS`。若代理返回 `DENIED`，核对控制台中保存的图床列表。

## 部署前检查

- 默认采用 `ALLOWLIST` 模式，服务端按域名精确放行公开 HTTPS 来源。SDK 的 `origins` 只决定前端改写哪些链接。代理路径中的原始地址可以解码，适合公开资源。
- 使用 `SIGNED` 模式时，由应用服务端签发限时链接。管理令牌和签名密钥只保存在服务端。
- Compose 将缓存保存在名为 `media` 的数据卷。默认容量为 10 GiB，预留 2 GiB 可用空间。原图在同一地址被替换后，可在控制台清除旧缓存并重新预热。

[运维手册](README.zh-CN.md) 包含请求参数、缓存淘汰、实况配对、访问策略、发布流程和样片测试。

## 本地开发

准备 Node.js 24、Java 21、Maven、ExifTool 和带有 libwebp、libx264 的 FFmpeg。在仓库根目录依次构建 SDK、控制台和服务端。启动前设置上文的图床域名和管理令牌。

```sh
npm ci --prefix sdk
npm test --prefix sdk
npm ci --prefix console
npm run build --prefix console
mvn -f server/pom.xml verify
java -jar server/target/mediadock.jar
```

## 许可

[MIT](LICENSE)
