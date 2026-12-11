# 贡献指南

## 开发

```bash
# 后端
./gradlew build

# UI
cd ui
pnpm install
pnpm build
```

## 提交 PR

- 从 `main` 创建分支
- 一个 PR 尽量只解决一个问题
- 修改图片处理、权限或原图访问逻辑时，请说明安全影响
- 提交前至少运行后端编译和 UI 类型检查：

```bash
./gradlew compileJava
cd ui && pnpm run type-check
```

## 二次开发与署名

本项目采用 GPL-3.0，并带有 [NOTICE](NOTICE) 中的附加署名条款。

Fork 或发布衍生作品时，请保留：

- 原始版权声明
- `LICENSE` 和 `NOTICE`
- 原仓库链接：<https://github.com/shxora/halo-plugin-privacy-image>
- “基于隐私图片（halo-plugin-privacy-image）修改”的说明
- 修改事实和日期

不要删除或伪造原作者署名，也不要把原项目直接宣称为自己的原创作品。

## 安全问题

安全问题请按 [SECURITY.md](SECURITY.md) 私下报告，不要在公开 PR 或 Issue 中附带可直接利用的原图绕过细节。
