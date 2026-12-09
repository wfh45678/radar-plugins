# Radar 第三方插件库（radar-plugins）

Radar 风控引擎第三方插件统一代码托管库——**公开透明、可审计**，后续由平台统一构建 jar（规划中）。

> **平台中立声明**：收录免费、不抽成、不排他、不卖推荐位；连接器（插件 jar）一律开源免费收录，
> 商业收费发生在供应商 API 服务侧（用户自带 API Key，供应商按量计费）。
> 入驻标准与流程见主仓 [供应商入驻指南](https://gitee.com/freshday/radar/blob/master/docs/vendor-guide.md)；
> **唯一收录索引面**是主仓 [PLUGIN_REGISTRY](https://gitee.com/freshday/radar/blob/master/PLUGIN_REGISTRY.md)（本库与自托管仓库同等对待）。
>
> 官方示例插件（含商业连接器范本 MOBILE_LOCATION_PRO）在主仓 [samples/](https://gitee.com/freshday/radar/tree/master/samples)，
> 不入本库；本库只收**第三方**插件。

## 目录结构

```
plugins/<plugin-key>/     每插件一目录，自包含（目录名 = 插件 KEY 的小写中划线形式，KEY 见各插件 FeatureMeta）
├── pom.xml               Maven 工程（依赖 cn.riskengine:radar-plugin-api:4.0.0，provided）
├── README.md             功能说明 / 参数 / 输出列 / 构建方法
├── LICENSE               插件自选开源协议（见下「许可」）
└── src/                  main + test（testkit 单测）
```

## 代码托管二选一（供应商/作者自选）

| 路径 | 流程 | 适合 |
|------|------|------|
| **A. 入驻本库**（推荐） | 主仓投稿 issue → 审核 → PR/平台方代迁代码 → 合并 | 想要公开审计背书 + 后续平台统一构建 jar |
| **B. 自托管** | PLUGIN_REGISTRY 挂你自己的仓库链接 | 需要自主发布节奏/IP 控制 |

## 构建

各插件目录 README 内附构建方法；通用前置是先安装主仓的
`radar-plugin-api` 与 `radar-plugin-testkit`（见[插件开发指南](https://gitee.com/freshday/radar/blob/master/docs/plugin-dev-guide.md)快速开始）。
jar 部署：引擎 `plugins/` 目录（重启生效）或管理端「插件管理」页上传（热重载）。

## 许可

以各插件目录内 `LICENSE` 为准；未声明者默认 **Apache-2.0**（跟随仓库根 LICENSE）。
