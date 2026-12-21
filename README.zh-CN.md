# MediaDock

[English](README.md) · [SDK 接入](sdk/README.md)

在 Markdown 和数据库中保存图床原始地址，页面渲染时生成代理链接。首次请求下载原片，后续请求直接读取磁盘。默认保留原始尺寸、EXIF 和内嵌视频。只有显式传入处理参数才会转换图片。

## 部署

准备一台装有 Docker Compose 的服务器，指定允许访问的公开图床域名。域名用小写，多个域名用逗号分隔。

```sh
export MEDIA_HOSTS=images.example.org,video.example.org
export MEDIA_ADMIN_TOKEN="$(openssl rand -hex 32)"
docker compose up --build -d
```

打开 http://127.0.0.1:8080/ ，输入环境变量中的管理令牌。可查看本次启动以来的原图命中和下载次数，批量预热、复制地址或清除缓存。令牌为空时关闭管理接口。公网部署时建议用独立域名反代并开启 HTTPS。

代理地址中的 Base64URL 可以解码，适用于公开资源。默认只允许 HTTPS 默认端口和精确匹配的图床域名，拒绝跳转。单文件上限 MEDIA_LIMIT 默认 100MB，下载并发 MEDIA_PARALLELISM 默认 8。

## 接口

source 为原始 URL 经 UTF-8 编码后生成的无填充 Base64URL 字符串。

| 请求 | 用途 |
| --- | --- |
| GET /v1/file/{source} | 读取原文件，支持 Range。可选参数 w、h 为 1 到 8192，单边等比缩放。q 为 1 到 100，format 可选 jpeg、png、webp。 |
| GET /v1/metadata/{source} | 文件类型、字节数、是否内嵌视频，以及可读取的 JPEG 宽高和相机型号 |
| GET /v1/motion/{source} | 提取 JPEG 尾部的 MP4。静态照片返回 NO_MOTION。苹果配对视频单独走 file 接口。 |
| GET /admin/stats | 当前进程的原图缓存命中次数和成功下载次数 |
| POST /admin/warmup、/admin/evict | 预热或清除缓存。请求体为最多 100 条原始地址组成的 JSON 数组，逐条返回执行结果。 |

管理接口使用 Authorization Bearer 令牌。错误响应包含 code、message、status。客户端用 code 判断业务逻辑，message 按 Accept-Language 提供中文和英文，其他语言回退到英文。

## 文件存储

默认使用 Docker 命名卷 media，挂载在 /data。独立运行 JAR 时通过 MEDIA_ROOT 指定目录，默认 ./data。

每个原始 URL 含查询参数计算 SHA-256，按前两位、接下来两位、完整摘要分三级目录存放。每个目录包含 original 原片、可选的 motion.mp4 和 image-* 派生图。临时下载完成后原子改名。单实例合并同源请求，失败后短暂冷却。一个数据卷只供一个实例写入。

默认关闭按时间过期，空间不足时自动清理。覆盖图床同名文件后，先清除对应缓存再预热。按需给数据卷设置容量限制并监控剩余空间。清空卷后按访问重新下载。

原片支持 JPEG、PNG、GIF、WebP、AVIF、HEIC、MP4 和 MOV。静态 JPEG、PNG、WebP 可用 FFmpeg 转换，WebP 输出依赖 libwebp。实况视频能否直接播放取决于浏览器的解码能力。

[本地构建与 npm 发布流程](README.md#development)

## 0.2 版使用说明

### 存储与预热

控制台可调整容量、预留磁盘、闲置天数、浏览器缓存时间和图床列表。保存到数据卷内的 policy.json 后，文件内的域名配置优先于 MEDIA_HOSTS。首次启动默认容量 10 GiB，预留 2 GiB，浏览器缓存 3600 秒。老缓存的原链接在下一次请求时补齐，首次校验会建立摘要基线。升级前请确认已有缓存容量。

每分钟执行一次清理。达到容量或预留空间阈值时优先删除派生文件，再按最近访问时间淘汰原片。处理中的临时文件需要额外磁盘空间。大批量导入时使用 POST /admin/jobs，参数与 warmup 一致，返回任务 ID。GET /admin/dashboard 可查看进度、最近 100 条请求和最近 24 小时趋势。任务与统计在重启后重置。

### 实况照片

苹果实况需要把静态照片和配套 MOV 一起预热，或分别读取元数据。文件名可以不同，服务根据相同的 ContentIdentifier 配对。安卓实况支持 JPEG、HEIC 中内嵌的 MP4，优先读取 XMP 目录、旧版偏移，再验证视频容器。原片已被图床压成静态图时返回 NO_MOTION。

浏览器播放可用 SDK 的 playback 方法，或在 motion 接口传 compatible=true。第一次播放会生成 H.264 视频并缓存，音轨转为 AAC。直接运行 JAR 需安装 ExifTool 和支持 libx264、libwebp 的 FFmpeg，Docker 镜像已包含这些依赖。

### 来源策略

MEDIA_MODE 默认 ALLOWLIST，按域名精确匹配。SIGNED 模式需要至少 32 字节随机密钥 MEDIA_SIGNING_KEY。使用服务端 SDK 签发请求，反代保留原始路径和查询字符串。PUBLIC 接受任意公网 HTTPS 来源，适合已配置访问控制的入口。签名只保护请求完整性，链接中的原始地址可以解码。

### 版本发布

服务端标签 v0.2.0 触发 GHCR 双架构构建。若要同步发布到 Docker Hub，在 GitHub 的 registry 环境中设置变量 DOCKERHUB_USERNAME 和机密 DOCKERHUB_TOKEN。首次发布后检查 GHCR 包可见性。设置 MEDIA_IMAGE 指向已发布版本，手动执行 `docker compose pull` 和 `docker compose up -d --no-build`。

GitHub 的 registry 环境只允许 v* 标签，npm 环境只允许 sdk-v* 标签。给两类标签设置创建和修改权限。服务器账号和 SSH 密钥无需交给 GitHub。

首次发行 SDK 时，在 sdk 目录执行 `npm ci`、`npm test`、`npm pack --ignore-scripts` 和 `npm stage publish ./mediadock-0.2.0.tgz --access public`，到 npm 核对内容并通过双因素认证批准。首版公开后，在包设置的 Trusted Publisher 里绑定 GitHub Actions，填写 IhaveBB、mediadock、publish-npm.yml、环境 npm，仅允许暂存。等下一版准备好再绑定，新授权需要在两天内完成验证。

后续更新 sdk/package.json 版本和锁文件，再推送对应标签，例如 sdk-v0.2.1。工作流在只读任务中测试和打包，用单独的 OIDC 任务将同一份 tgz 提交到 npm，批准后才对外可见。

### 样片和压力测试

本地验证使用 [NightMean 的公开样片](https://github.com/NightMean/MotionPhotoSamples) 和 [小米 17T 样片](https://github.com/lucky0523/lossless-motionphoto-mux/tree/9e1bd0757a4d7c737c2d8fa8f0f887ea91497722/samples)。将 iPhone 15 照片和视频分别命名为 1.HEIC、2.MOV，和安卓原片放在同一空目录，执行 `mvn -f server/pom.xml -Dsamples=/path/to/samples test`。测试验证配对、转码和 ffprobe 识别结果。

本地 Java 21 热缓存测试使用 32 并发、1024 次 1 KiB Range 请求，全部返回 206，耗时约 276 ms，P95 为 15.9 ms。测试走回环地址，公网带宽与首次回源需在实际部署环境测量。
