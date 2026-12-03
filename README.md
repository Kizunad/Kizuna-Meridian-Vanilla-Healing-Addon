# Kizuna's Meridian Vanilla Healing Addon

Minecraft 26.2 Fabric 的独立原版治疗适配：治疗进入身体 HP，原版血条只显示身体状态。

使用与验证说明以 [Wiki](docs/wiki/Home.md) 为准；许可为 PolyForm Noncommercial 1.0.0。

## 构建与测试

不需要维护者用的 kz 脚本。装好 JDK 25，把 [Kizuna-Meridian-Mod-Framework](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework) 和本仓克隆到同一个目录，在本仓目录运行：

```sh
python3 ../Kizuna-Meridian-Mod-Framework/scripts/siblings.py
./gradlew test
```

`siblings.py` 克隆缺的兄弟仓，并编好编译时要读的别的仓 JAR。GameTest、客户端验收和提 PR 的约定见[参与开发](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework/blob/main/CONTRIBUTING.md)。
