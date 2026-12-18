## 1. 实现

- [x] 1.1 `retrieveWithSkipped` 向量融合循环改用过滤后保留计数器，重编号 `vectorRank` 1..N 并同步 RRF 权重
- [x] 1.2 保持 `vectorScore`、词法名次累加、RRF 排序、前 20 截断、rerank 与响应字段不变

## 2. 测试

- [x] 2.1 补充向量路径过滤后名次连续测试：metadata 不匹配、documentIds 不匹配与不存在的分片跳过后保留候选 `vectorRank=1..N`
- [x] 2.2 断言过滤场景下 `rrfScore` 按新名次 `1/(60+vectorRank)` 计算且不再沿用过滤前下标

## 3. 文档与收尾

- [x] 3.1 更新 `docs/architecture.md` 与 `docs/coverage.md` 记录过滤后名次连续语义与 P31 实现入口
- [x] 3.2 更新 `docs/changelog.md` 与 `docs/backlog.md`（移除已完成项并重编号）
- [x] 3.3 运行 `mvn -q test` 与 `bash scripts/check.sh`，同步主规格并归档该变更
