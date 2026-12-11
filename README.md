# 隐私图片（Privacy Image）

给 Halo 默认富文本编辑器增加「隐私图片」：文章里插入的照片会由服务端生成一份独立的模糊副本。普通访客只能拿到模糊图，作者登录后自动看到原图，原图不会出现在文章 HTML 中。

这是一个独立 Halo 插件，不需要修改主题源码。

- Halo：`>= 2.27.0`
- 插件版本：`1.0.0`
- License：GPL-3.0（附加署名条款，见 [NOTICE](NOTICE)）

## 截图

编辑器里插入隐私图片：

![编辑器上传界面](docs/editor.png)

作者登录后显示原图，可调整模糊方式、隐私强度，并预览访客效果：

![作者看到原图](docs/public-owner.png)

普通访客只看到模糊副本：

![访客看到模糊图](docs/public-anonymous.png)

自定义下拉框（非原生 select）：

![自定义下拉框](docs/dropdown.png)

## 功能

- 默认编辑器「+ / 插入内容」菜单增加「隐私图片」
- Slash Command（输入 `/`）也可插入
- 支持本地图片上传
- 支持高斯模糊和马赛克
- 隐私强度 20–100 可调
- 上传后可以点「编辑隐私图片」替换图片，或只重新生成模糊效果
- 可勾选「预览访客效果」查看公开效果
- 一篇文章可以插入多张隐私图片
- 作者登录后自动显示原图
- 访客只返回模糊图
- 原图接口只允许上传者/超级管理员访问；未授权访问返回 404

## 工作原理

```text
高清原图
  ↓
保存到插件私有数据目录（不公开）
  ↓
缩小到最长边 64px
  ↓
高斯模糊 / 马赛克
  ↓
放大到展示尺寸（最长边 1600px）
  ↓
重新编码 JPEG，移除 EXIF/IPTC 等元数据
  ↓
保存为独立模糊副本
```

- 高斯模糊：在 64px 小图上做半径 0–3px 的模糊，再放大
- 马赛克：按强度使用约 3–15px 的马赛克块
  - 强度 20：约 3px
  - 强度 100：约 15px
- 原图和模糊图都是服务端生成的独立文件，不是 CSS 遮罩或前端模糊
- 模糊副本会重新编码，不携带原图 EXIF

## 安全设计

文章 HTML 中只写入：

```html
<img src="/apis/api.privacyimage.halo.run/v1alpha1/privacy-images/{id}/view"
     data-privacy-image-id="{id}">
```

没有原图地址。

- `GET /view`：匿名可访问；上传者/超级管理员返回原图，其他访客返回模糊图
- `GET /original`：仅上传者/超级管理员可访问，其他请求返回 404
- 响应带 `Cache-Control: private, no-store, max-age=0` 和 `Vary: Cookie`，避免共享缓存把作者原图带给访客
- 原图文件名随机，存储在插件私有数据目录，不走 Halo 附件公开路径
- 匿名角色只被授予 `view` 所需的只读权限

> 注意：任何模糊处理都不是对抗专门 AI 重建的绝对安全措施。当前方案会移除高频细节并重新编码，正常访客无法恢复文字和人脸细节，但不要把它当作高价值敏感照片的唯一保护。

## 安装

1. 在 Halo 后台进入「插件」
2. 上传 `plugin-privacy-image-1.0.0.jar`
3. 启用插件

要求 Halo `>= 2.27.0`。

## 使用

1. 打开文章编辑器
2. 点击工具栏的「+」或输入 `/`
3. 选择「隐私图片」
4. 选择本地图片
5. 选择高斯模糊/马赛克，调节隐私强度
6. 点击「上传并生成模糊图」
7. 保存文章

上传后可以：

- 切换模糊方式、调整隐私强度
- 勾选「预览访客效果」查看访客看到的图
- 点击「编辑隐私图片」替换图片，或只重新生成模糊效果
- 删除编辑器里的图片块

## 权限

插件定义了角色模板：

- `隐私图片管理`：上传、重新生成、删除
- 匿名角色：只读 `view`，用于公开文章加载模糊图

超级管理员默认拥有全部权限。普通作者如果要使用上传按钮，需要在用户角色里分配「隐私图片管理」。

## 数据与备份

原图、模糊图和模型记录都保存在：

```text
/root/.halo2/plugins/privacy-image/data
```

Halo 的整站备份不一定包含插件私有目录，重要数据请单独备份该目录。

## 已知限制

- 依赖 Java ImageIO 支持的格式（JPEG、PNG、GIF、BMP 等）；HEIC/AVIF 是否可用取决于 JRE
- 单张上传限制 25MB
- 原图当前允许上传者和超级管理员查看；如果要求严格“仅上传者本人”，可以去掉管理员判断
- 插件不会自动清理未使用的孤立文件；删除文章里的图片块只移除节点，不删除后台文件
- 模糊强度是安全性与可辨认度的折中，请根据图片敏感程度选择

## 开发

```bash
# 后端
./gradlew build

# UI
cd ui
pnpm install
pnpm build
```

构建产物：

```text
build/libs/plugin-privacy-image-1.0.0.jar
```

技术栈：

| 项目 | 用途 |
| --- | --- |
| Halo 2.27 | 插件运行平台 |
| `@halo-dev/richtext-editor` | Tiptap 编辑器扩展、NodeView |
| `@halo-dev/ui-shared` | 插件 UI 注册 |
| `@halo-dev/components` | Halo 风格按钮、下拉框、Toast |
| `@halo-dev/api-client` | Console API / Axios 实例 |
| Spring WebFlux | 自定义 API |
| Java ImageIO | 图片缩放、模糊、JPEG 重编码 |
| Halo plugin-starter | 项目脚手架 |

## 项目来源

本项目最初基于 Halo 官方 [plugin-starter](https://github.com/halo-sigs/plugin-starter) 脚手架创建，随后针对「隐私图片」场景重写了后端模型、图片处理、权限和编辑器扩展。

- 上游脚手架：<https://github.com/halo-sigs/plugin-starter>
- 原项目仓库：<https://github.com/shxora/halo-plugin-privacy-image>
- 作者：Anomity（GitHub: [shxora](https://github.com/shxora)）

## 版权与二次开发

本项目允许二次开发、Fork、修改和分发，包括商业使用，但必须遵守 [GPL-3.0](LICENSE) 以及 [NOTICE](NOTICE) 中的附加署名条款。

分发或发布衍生作品时，请做到：

1. 保留原始版权声明、`LICENSE` 和 `NOTICE`
2. 注明项目来源，并链接回原仓库：
   <https://github.com/shxora/halo-plugin-privacy-image>
3. 说明你的作品“基于隐私图片（halo-plugin-privacy-image）修改”
4. 按 GPL-3.0 以相同许可证公开衍生作品的源码
5. 修改过的文件注明修改事实和日期
6. 不要删除或伪造原作者署名，也不要把原项目直接宣称为自己的原创作品

如果只是在自己的 Halo 站点使用本插件，不需要在博客页面额外标注；上述署名要求针对**再分发或发布衍生作品**。

## 安全问题

如果发现原图绕过、越权访问、缓存泄漏等问题，请不要公开提交包含利用细节的 Issue，优先通过 GitHub Security Advisory 私下报告，或在 Issue 中只描述影响范围，等待维护者联系。

## License

GNU General Public License v3.0。完整文本见 [LICENSE](LICENSE)；附加署名条款见 [NOTICE](NOTICE)。
