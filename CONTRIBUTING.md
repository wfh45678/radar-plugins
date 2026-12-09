# 插件收录与贡献流程

## 商业供应商（数据/能力服务商）

1. **前置阅读**：主仓[插件开发指南](https://gitee.com/freshday/radar/blob/master/docs/plugin-dev-guide.md)（`FeatureProcessor` 4.0 契约）与[供应商入驻指南](https://gitee.com/freshday/radar/blob/master/docs/vendor-guide.md)；
2. **投稿**：主仓 [plugin_submission issue 模板](https://github.com/wfh45678/radar/issues/new?template=plugin_submission.yml)（商业模式选「商业」，填免费试用额度与资质说明）；
3. **审核**：平台方核对契约符合性 / 文档完整性 / 免费额度 / 资质自证（涉个人信息/征信数据）；
4. **代码进入本库**：作者提 PR 到 `plugins/<plugin-key>/`（小写中划线目录名，或平台方代迁）；
5. **收录**：主仓 PLUGIN_REGISTRY 商业插件表加行。

## 社区个人插件（免费）

同上，省略免费额度/资质步骤；商业模式选「免费」。

## 技术要求（合并门禁）

- 实现 radar-plugin-api **4.0 `FeatureProcessor`** 契约（v3 `Plugin` 契约已随 v5.0 移除支持）；
- 附 **testkit 单测**（参照主仓 `samples/radar-plugin-commercial-demo`，零真实外呼）；
- 遵守失败隔离语义（业务失败抛 `FeatureException`，不阻断事件链路）；
- 隐私红线：敏感字段（手机号/证件号/Key 等）不落插件日志、异常消息不回显完整响应体；
- `plugins/<plugin-key>/` 目录自包含：pom.xml + README + LICENSE + src；
- 远程插件需在 README 公示服务端点域名（用户侧出访 allowlist 配置用）。

## 审核与合并

master 写权限仅平台方维护者；PR 审核通过后由平台方合并。收录后 PLUGIN_REGISTRY
（主仓）是唯一索引面——本库不做推荐位、不排他，与自托管仓库同等对待。
