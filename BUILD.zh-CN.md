# 构建与隔离复测

本分支在 Linux、JDK 25、Gradle 9.9.4、Python 3.12 下构建。使用实际 Paper 26.2 build 112 的 libraries 和 16 个锁定依赖。源包包含服务端插件与 API 的 Java 源码、测试、构建文件、试跑路径算法和图册模板。随包的实景在测试套件 `captures/` 下。无需下载旧地图或其他服务器目录。

## 构建

使用已同意适用条款的个人隔离测试环境。将全新 Paper 测试副本目录完整路径放入 `CLEAN`，把对应 Paper JAR 的完整路径放入 `PAPER`。使用匹配的 JDK 与 Gradle，源包内不附带可执行的 Gradle wrapper。若已有启用依赖下载与缓存的构建环境，可在项目根目录运行以下命令。

```bash
export PAPER_LIBRARIES="$CLEAN/libraries"
export DR_DEPENDENCIES="$PWD/build-inputs"
python3 -B qa/dependencies.py "$DR_DEPENDENCIES"
gradle --no-daemon --no-configuration-cache --max-workers=2 core:test core:shadowJar
```

`qa/artifacts.lock` 列出地址、相对文件名和校验值。下载器只写入专用目录，目标内容不匹配时终止。已有缓存时对依赖检查加 `--check-only`，Gradle 加 `--offline`。第一次仍需要取得构建工具和 Shadow 插件等 Gradle 依赖。请同时设置两个环境变量。成品在 `core/build/libs/`，使用后缀含 `-sj.` 的维护版 JAR。

## 本地复测

以下测试只运行在回环地址 127.0.0.1 的 26352 端口。探针只接受测试副本的本地控制台，测试玩家名称以 Lab 开头。除可复用的 libraries、versions、cache 和已接受的 EULA 文件外，不从干净模板复制地图、插件、账号、权限信息或用户数据。保留该模板供重试，每次选择一个全新的输出目录 `TRIAL`，不要使用面板或生产服务作为模板。

```bash
export JAR="$(find "$PWD/core/build/libs" -name 'DeathRun-Classic26-*-sj.*.jar' -print -quit)"
python3 -B qa/verify.py "$CLEAN" "$PAPER" "$JAR" "$DR_DEPENDENCIES" "$TRIAL"
```

- `--build-only` 用实际 JAR 检查路线和碰撞空间，编译专用测试探针，不开服。`--only landing menus` 等只运行指定组。完整清单见 `qa/verify.py`。功能测试可用 `--quick` 限制 Java 分层编译，性能解读要保留这一条件。
- `botany` 在两个独立世界用物品栏切换和真实点击包验证 24 个机关，检查坠落复活、两场同时运行和退出。`strides` 从实际 JAR 提取两张地图的方块，计算宽台与金台路线，使用协议移动、原版近似跳跃曲线和服务端碰撞检查过门。测试角色由程序控制，仍须真人试玩。
- `multitrack` 使用 PyYAML 6.0.3。该组先在新副本中创建两座开发用平坦测试场，配置三关和六关、3 个和 23 个机关，与纸鸢港并行开局。测试覆盖不同人数和新旧规则的相互影响，不读入旧地图文件或用户世界。
- 依次创建新副本，日志和证据只写入测试子目录。成功后移除新生成副本里重复的三份运行库。可用 `--keep-copies` 保留。测试过程中模拟受阻回调、强制断开、保存时中断和进程故障，限定在新启动的测试实例。严禁上传 RunPilot、替换自己的 server.properties 或把离线测试服暴露给网络。
- `ledger.json` 列出测试结果与哈希。若中断，保留失败记录，另开新目录复测失败组。`qa/tick_stats.py` 读取 `measured.csv`，按标记统计实际游戏刻。JVM 版本查询、身份公钥访问在隔离时可能不可用，运行器识别这些外网提示。预期的故障注入有单独断言。
- 试跑用程序生成的移动包经过服务端碰撞检测，记录门序、脚下位置和终点。实景与鼠标键盘交互另用原版客户端核验。两类证据都无法代替真实朋友同玩的反馈。

## 服务器维护包

游戏更新和图册单独留档。要先制作维护包，先用 `python3 -B qa/bundle.py --server-only` 生成专用的 `dist-server/` 源码包。在空目录解压，核对内容摘要，禁用构建缓存后复建，确认两个 JAR 逐字节一致。用本版测试报告、复建目录和实测记录调用 `python3 -B qa/bundle.py --server-only --kit EVIDENCE REBUILD REPORT`，再运行 `python3 -B qa/audit.py --server-only dist-server/DeathRunRepair-Kit-26.2.zip`。

两种包都验证源码可复建、对应版本的全部服务端测试、旧图复测、路线、计时及故障记录。维护包还需核对赛道计时测试，不允许混入上一版图册。图文包另验当前版本客户端截图和图册。默认图文验收会拒绝维护包。生成前请保全旧版本，脚本遇到已有的同名源码包或组装包会停止。

## 离线图册与交付校验

将本版实景 PNG 放入 `previews/client/`。用 `python3 -B qa/kite_atlas.py "$JAR" "$TRIAL/journey.json"` 从对应构建和试跑记录生成离线 HTML。需 ffmpeg 的 WebP 编码支持。开发验收用 Python Playwright 和 Chromium，运行 `python3 -B qa/inspect_atlas.py previews/Kite-Atlas.html "$TRIAL/layout"` 覆盖 8 种窗口，通过浏览器离线上下文载入完整正文，检查按钮、路线、时间轴、图片和离线行为。5 个窄屏视口还会模拟触摸滑动、轻碰和反向翻页。阅读成品无需任何构建工具。

`python3 -B qa/bundle.py` 仅打包明确列出的源码、文档和许可。发布测试包前从源码 ZIP 解压到空目录，复核 SHA-256 清单，离线重建并逐字节比较 JAR。打包器的 `--kit` 模式要求汇总证据目录、独立重建目录和本版实测摘要，任一测试失败、截图或摘要引用错误版本都会中止。交付物不包含服务器实现、运行时、地图数据、玩家快照或面板地址。
