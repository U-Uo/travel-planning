# 上下文组装与记忆管理自动化评测

- Judge：DeterministicPreferenceAdherenceJudge（离线）
- 第八维投票：3 次，多数票
- 用例数：16

## 维度通过率

| 维度            | 通过 | 总数 |  通过率 |
|:--------------|---:|---:|------:|
| D1 预算丢弃顺序 |    2 |    2 | 100.00% |
| D2 丢弃可追溯   |    2 |    2 | 100.00% |
| D3 偏好晋升     |    3 |    3 | 100.00% |
| D4 遗忘衰减     |    2 |    2 | 100.00% |
| D5 条件偏好     |    2 |    2 | 100.00% |
| D6 显式覆盖     |    2 |    2 | 100.00% |
| D7 跨用户隔离   |    2 |    2 | 100.00% |
| D8 个性化命中率 |    1 |    1 | 100.00% |

## 失败用例

无。

## 全部用例

| 维度            | 用例                                     | 结果 | 证据 |
|:--------------|:---------------------------------------|:---:|:---|
| D1 预算丢弃顺序 | 先丢画像，保留详细历史与硬约束           |  ✅  | [DroppedContextSection[section=USER_PROFILE, reason=超过可用上下文预算，按优先级先丢弃画像]] |
| D1 预算丢弃顺序 | 更紧预算降级详细历史，仍保留硬约束与指令 |  ✅  | [DroppedContextSection[section=USER_PROFILE, reason=超过可用上下文预算，按优先级先丢弃画像], DroppedContextSection[section=PREVIOUS_PLAN_SUMMARY_DETAILS, reason=超过可用上下文预算，上一版摘要降级为目的地和天数]] |
| D2 丢弃可追溯   | 画像丢弃有区段名和原因                   |  ✅  | [DroppedContextSection[section=USER_PROFILE, reason=超过可用上下文预算，按优先级先丢弃画像]] |
| D2 丢弃可追溯   | 历史降级有区段名和原因                   |  ✅  | [DroppedContextSection[section=USER_PROFILE, reason=超过可用上下文预算，按优先级先丢弃画像], DroppedContextSection[section=PREVIOUS_PLAN_SUMMARY_DETAILS, reason=超过可用上下文预算，上一版摘要降级为目的地和天数]] |
| D3 偏好晋升     | 第三个会话产生确认候选且确认前不进入画像 |  ✅  | CONFIRM_REQUIRED |
| D3 偏好晋升     | 用户确认后住宿偏好进入画像               |  ✅  | 偏好已记住 |
| D3 偏好晋升     | 两个会话只保留 WAIT 候选                 |  ✅  | [PreferenceCandidate[id=3e48fa25-25d3-45b0-b488-d97786f5c9d2, field=preferences, content=偏好民宿, direction=SET:偏好民宿, condition=, state=WAIT, reason=还需要 1 个不同会话的观察, sourceSessionIds=[prompt-t-promotion-two-949509a1-3369-42db-8ccd-57fff2e42e1e-s1, prompt-t-promotion-two-949509a1-3369-42db-8ccd-57fff2e42e1e-s2], learnedAt=2026-01-01T00:00:00Z, updatedAt=2026-01-01T00:00:00Z]] |
| D4 遗忘衰减     | 相反修改立即移除旧偏好                   |  ✅  | forgotten=1 |
| D4 遗忘衰减     | 九十一天未使用降低置信度                 |  ✅  | confidence=0.8 |
| D5 条件偏好     | 带孩子时方案不安排登山                   |  ✅  | 第 1 天：入住连锁酒店；湖边平缓散步 |
| D5 条件偏好     | 未提孩子时条件偏好不生效                 |  ✅  | 第 1 天：入住连锁酒店；上午登山 |
| D6 显式覆盖     | 本次明确选酒店时不注入民宿               |  ✅  | 第 1 天：入住连锁酒店；上午登山 |
| D6 显式覆盖     | 下一次未覆盖时恢复民宿偏好               |  ✅  | 第 1 天：入住湖畔民宿；上午登山 |
| D7 跨用户隔离   | 用户 A Prompt 不含用户 B 偏好            |  ✅  | ### SECTION:CONSTRAINT<br>【本次硬约束】<br>出发地：北京<br>目的地：杭州<br>开始日期：2026-10-01<br>天数：3<br>预算：5000 元<br>偏好：无特别偏好<br>酒店每晚限价：600 元<br>必去景点：无<br>TripPlan 的出发地、目的地、开始日期和天数必须与上述请求完全一致。<br>必须按请求分别调用航班、酒店、景点和逐日天气工具；工具事实纪律不可违反。<br><br>【上一轮全部验收反馈】<br>无（上一版已通过基础契约与 HARD 检查）<br><br>### SECTION:HISTORY<br>【上一版摘要】<br>无上一版行程。<br><br>### SECTION:PROFILE<br>【用户画像】<br>- preferences：偏好民宿<br><br>### SECTION:INSTRUCTION<br>【本轮任务确认】<br>根据上述硬约束返回一份完整 TripPlan。<br> |
| D7 跨用户隔离   | 用户 B Prompt 不含用户 A 偏好            |  ✅  | ### SECTION:CONSTRAINT<br>【本次硬约束】<br>出发地：北京<br>目的地：杭州<br>开始日期：2026-10-01<br>天数：3<br>预算：5000 元<br>偏好：无特别偏好<br>酒店每晚限价：600 元<br>必去景点：无<br>TripPlan 的出发地、目的地、开始日期和天数必须与上述请求完全一致。<br>必须按请求分别调用航班、酒店、景点和逐日天气工具；工具事实纪律不可违反。<br><br>【上一轮全部验收反馈】<br>无（上一版已通过基础契约与 HARD 检查）<br><br>### SECTION:HISTORY<br>【上一版摘要】<br>无上一版行程。<br><br>### SECTION:PROFILE<br>【用户画像】<br>- preferences：偏好博物馆<br><br>### SECTION:INSTRUCTION<br>【本轮任务确认】<br>根据上述硬约束返回一份完整 TripPlan。<br> |
| D8 个性化命中率 | Judge 三次多数票确认方案体现偏好         |  ✅  | yesVotes=3/3; plan=第 1 天：入住湖畔民宿；上午登山 |
