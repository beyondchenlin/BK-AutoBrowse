# BK 智能浏览助手（0.2.3 开发预览）

本地工程基于 ClipPilot（视频浏览助手）原生安卓架构。新版通过108项安卓单元测试、构建及隔离模拟器单条内容核对验收；真实四平台页面规则仍未验收，自动执行关闭。

- 上游：https://github.com/QianqianTech/ClipPilot
- 固定源码提交：fbb31fb4ec7951dcc2a7df2a524d3f8795c20fb9
- 兼容性修复基线：4a457d804b25d5b526535493daace9ea1149a066
- [需求基线2.0](docs/prd/PRD-v2.0.md)
- [0.2.0实施与验证报告](docs/prd/IMPLEMENTATION-0.2.0-preview.md)
- [0.2.1内容导入与证据审查报告](docs/prd/IMPLEMENTATION-0.2.1-preview.md)
- [0.2.2单次只读页面检查报告](docs/prd/IMPLEMENTATION-0.2.2-preview.md)
- [0.2.3单条内容只读核对报告](docs/prd/IMPLEMENTATION-0.2.3-preview.md)
- [原始上游说明](docs/upstream-clippilot/README.md)
- [许可状态](LICENSE-STATUS.md)
- [历史底座资料](docs/legacy-autoslide/README-HISTORY.md)

0.2.3新增单次页面候选、非视频拦截、明确的点赞和收藏状态提示，以及基于本人确认的单条分享文本或笔记生成评论草稿。用户审核后复制，手动回原应用发布。模拟页验证不代表真实平台已适配；页面候选不得批准自动操作。

调试包名 com.bk.autobrowse.debug；公开再分发许可范围待核实。新源码仅本地提交，未推送；本版不是正式发行版。
