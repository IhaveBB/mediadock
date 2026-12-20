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

代理地址中的 Base64URL 可以解码，适用于公开资源。只允许 HTTPS 默认端口和精确匹配的图床域名，拒绝跳转。单文件上限 MEDIA_LIMIT 默认 100MB，下载并发 MEDIA_PARALLELISM 默认 8。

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

文件长期保留。覆盖图床同名文件后，先清除对应缓存再预热。按需给数据卷设置容量限制并监控剩余空间。清空卷后按访问重新下载。

原片支持 JPEG、PNG、GIF、WebP、AVIF、HEIC、MP4 和 MOV。静态 JPEG、PNG、WebP 可用 FFmpeg 转换，WebP 输出依赖 libwebp。实况视频能否直接播放取决于浏览器的解码能力。

[本地构建与 npm 发布流程](README.md#development)
