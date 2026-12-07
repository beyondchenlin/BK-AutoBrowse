# BK 智能浏览助手（0.2.1 开发预览）

本地正式工程已从历史 AutoSlide（安卓自动滑动器）底座迁移至 ClipPilot（视频浏览助手）原生安卓工程。新版通过85项安卓单元测试、8项证据审查测试、构建和隔离模拟器分享导入验收；真实平台页面规则未验收，自动执行关闭。本版不是正式发行版。

- 上游：https://github.com/QianqianTech/ClipPilot
- 固定源码提交：fbb31fb4ec7951dcc2a7df2a524d3f8795c20fb9
- 兼容性修复基线：4a457d804b25d5b526535493daace9ea1149a066
- [需求基线2.0](docs/prd/PRD-v2.0.md)
- [0.2.0实施与验证报告](docs/prd/IMPLEMENTATION-0.2.0-preview.md)
- [0.2.1内容导入与页面证据审查报告](docs/prd/IMPLEMENTATION-0.2.1-preview.md)
- [原始上游说明](docs/upstream-clippilot/README.md)
- [许可状态](LICENSE-STATUS.md)
- [历史底座资料](docs/legacy-autoslide/README-HISTORY.md)

本地预览提供四平台研究计划、单条文本分享导入、用户内容笔记、主题匹配、本人核对的点赞/收藏状态、评论草稿生成及确认复制。页面证据审核为独立离线开发工具，不批准外部动作。未实现真实平台自动页面识别及独立互动状态核验。评论由用户自行决定是否在平台发表。

调试包名 com.bk.autobrowse.debug，与旧包隔离；公开源码再分发及正式发行前仍需核实作者口头授权的具体范围。新源码仅本地提交，未推送。
