# 代码来源和许可

本目录配合压缩包内的 `LICENSE` 和 `qa/artifacts.lock` 使用。保留了原作者的版权声明。下表列出二次维护的基础和构建依赖，锁定文件记录每项依赖的版本、下载来源和 SHA-256。

| 项目 | 来源 | 说明 |
|---|---|---|
| DeathRun Classic26 | [Carloslixiang-max/DeathRun-Classic26](https://github.com/Carloslixiang-max/DeathRun-Classic26/tree/a763fa7a708a02ee6166cb29ad3ed9dd9ee46b6a) | 基于 CIlie23/DeathRun 1.4.1 的分支。保留上游 GNU AGPL v3 和作者标注。本次为不同的修改版，含完整插件源码、构建和修改记录 |
| LiteCommands 3.5.0 | [上游许可](https://github.com/Rollczi/LiteCommands/blob/v3.5.0/LICENSE) | Apache-2.0，含 annotations、core、bukkit、programmatic、framework |
| Okaeri Configs 5.0.5 | [上游许可](https://github.com/OkaeriPoland/okaeri-configs/blob/master/LICENSE) | MIT，Sandra Sawicka。含 core、serdes-bukkit、yaml-bukkit。附上游许可文本，未取得同名版本标签 |
| Commons IO 2.17.0 | Apache Software Foundation | 许可全文及 NOTICE 来自该版本 JAR |
| Expressible 1.3.6 | [项目](https://github.com/dzikoysk/expressible) | Apache-2.0，依据对应版本 POM |
| ExpiringMap 0.5.11 | [项目](https://github.com/jhalterman/expiringmap) | Apache-2.0，依据对应版本 POM |
| zip4j 2.11.5 | [项目](https://github.com/srikanth-lingala/zip4j) | Apache-2.0，依据对应版本 POM |
| JetBrains Annotations 26.0.2 | [项目](https://github.com/JetBrains/java-annotations) | Apache-2.0，依据对应版本 POM。该库的注解元数据由 Shadow 打包 |

运行服自行提供 Paper 26.2、WorldEdit 7.4.5 和需要时的 PlaceholderAPI。JUnit、隔离测试探针、脚本、Gradle、JDK、Minecraft 服务端、客户端及第三方地图文件都不会打入游戏插件。第三方软件、商标和游戏画面权利归各自权利人。纸鸢港由本分支的形状与方块生成逻辑创建，未导入旧世界或外部地图。服务器未获官方背书。

## 向玩家提供本版源码

构建 `1.4.1-classic26.13-sj.24` 对应 [GitHub 源码分支](https://github.com/Carloslixiang-max/DeathRun-Classic26/tree/sanjie-sj24)。玩家在选图和等候界面能看到 `/dr source`。此命令只为请求者打开带链接的虚拟书，链接由玩家选择是否打开。游戏插件不托管文件、不自动请求页面，也不在登录或加入时发送聊天消息。

网络提供修改版时，按 GNU AGPL v3 第 13 条向所有参与者免费提供对应版本的完整源码。上线前请用未登录的浏览器核实链接、分支和构建版本，确认能下载。保留版本对应的分支或快照。

继续修改后，请在部署前更新源码公开地址。可将供玩家使用的 HTTPS 下载地址单独写入 `plugins/DeathRun/source-url.txt`。地址不得包含登录凭据、授权参数、内部域名或私人信息。重启后在隔离副本手动检查。缺失或格式错误时程序回退到本分支的地址，无法自动判断链接指向的版本。衍生版必须自行确认链接确实匹配。
