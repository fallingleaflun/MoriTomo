# MoriTomo 项目协作规范

## Git 提交规范

- 所有提交必须使用 Conventional Commits 格式：
  `<type>(<scope>): <中文摘要>`
- `<type>` 使用 `feat`、`fix`、`refactor`、`test`、`docs`、`build`、`chore` 等标准类型。
- `<scope>` 使用受影响的模块或功能区域，例如 `dictionary`、`search`、`ai`、`vocabulary`、`sync`、`ui`、`build`。
- 提交摘要和正文必须使用中文，并详细写明本次修改的范围、关键行为变化、数据或接口影响，以及实际执行过的验证。
- 不得使用含义模糊的摘要，例如“更新代码”“修复问题”或“完成功能”。
- 一个提交应保持单一目的；不得混入无关格式化、生成文件或用户未要求的修改。

推荐格式：

```text
feat(dictionary): 实现离线词典包安装与日语搜索

- 增加词典包清单校验、原子安装和版本回滚。
- 实现假名规范化、常见活用还原与搜索结果排序。
- 增加词典安装失败和未安装状态的界面反馈。

验证：
- 执行 `./gradlew.bat assembleDebug testDebugUnitTest`。
- 使用本地测试词典包验证安装、搜索和错误处理。
```

