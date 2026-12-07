# BK 智能浏览助手（0.2.2 开发预览）

本地工程已从历史 AutoSlide（安卓自动滑动器）迁移至 ClipPilot（视频浏览助手）原生安卓架构。新版通过96项安卓单元测试、8项离线证据审查测试、构建及隔离模拟器单次只读采样验收；真实平台页面规则仍未验收，自动执行关闭。

- 上游：https://github.com/QianqianTech/ClipPilot
- 固定源码提交：fbb31fb4ec7951dcc2a7df2a524d3f8795c20fb9
- 兼容性修复基线：4a457d804b25d5b526535493daace9ea1149a066
- [需求基线2.0](docs/prd/PRD-v2.0.md)
- [0.2.0实施与验证报告](docs/prd/IMPLEMENTATION-0.2.0-preview.md)
- [0.2.1内容导入与证据审查报告](docs/prd/IMPLEMENTATION-0.2.1-preview.md)
- [0.2.2单次只读页面检查报告](docs/prd/IMPLEMENTATION-0.2.2-preview.md)
- [原始上游说明](docs/upstream-clippilot/README.md)
- [许可状态](LICENSE-STATUS.md)
- [历史底座资料](docs/legacy-autoslide/README-HISTORY.md)

新版保留四平台研究计划、单条分享导入、内容笔记、主题匹配、本人核对的互动状态及评论草稿。运行管理新增单次只读页面结构检查，明确授权后仅采样指定窗口的脱敏结构，不执行手势、点击、输入或发布。模拟样本不得用于证明真实平台适配；人工归类的样本还需独立审查。未完成真实页面识别及外部互动状态独立核验。

调试包名 com.bk.autobrowse.debug；公开再分发许可范围待核实。新源码仅本地提交，未推送；本版不是正式发行版。
