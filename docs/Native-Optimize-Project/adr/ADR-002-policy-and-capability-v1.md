# Policy／capability v1 契約

> 本 ADR 保留決策與當時驗證依據；目前進度、工具身分及仍需處理的工作以 [PROGRESS](../PROGRESS.md) 為準，不將歷史狀態作現行待辦。

狀態：已實作，驗證範圍見收尾結果。schema 為 `facet-policy/1`，規範檔為 `schemas/policy-v1.schema.json`。本 ADR 固定原輸入的方法／region 契約；P3 的 IR provenance 與衍生政策傳遞尚未實作。

政策綁定整份輸入 JAR 的 SHA-256，方法使用精確的 `owner#name#descriptor`。重複 JSON key、未知欄位／版本、錯誤 descriptor、重複 region／方法及過期 input hash 都會拒絕。跨 region 同時保留所有最低要求，allowed backend 取交集；空交集拒絕。`critical` 的最低後端固定為 `native-vm`，目前沒有任何實際後端能滿足它。`--vm-nativeize-runtime` 的部分 Native 化仍是 `java-vm`，不能滿足 critical。protected／critical 另需固定的 `--profile` 契約。

`--policy`、`--profile`、`--report` 與 `--classpath` 都由 Main 接收。未帶 policy 的舊流程標為 `legacy-validation-unbound`，只有功能測試用途，不形成強防護承諾。需要依賴的原始 class 會先在隔離 loader 中連結／驗證，過程不執行 `<clinit>`；缺依賴須補 `--classpath`，屬基礎設施失敗，不能算能力拒絕。ASM 9.8 的資料流檢查再核對原始 stack／locals，避免移除 Code 後放過偽造容量及非法分支。這不是新的 IR verifier。

已知能力拒絕使用 `CapabilityRejected`，區分 backend、eligibility phase、精確 identity 與 reason code。internal error、compiler／resource／class 缺失及未知 CLI 不使用這個型別。VM 不支援的 monitor、兩後端的 signature-polymorphic、caller／Lookup 身分不能保留的呼叫明確拒絕；synchronized target 只經 JVM 方法入口，沒有 internal／AOT body-call 路徑。

2026-10-15 conversion receipt 更新為 `facet-conversion/2`（policy schema 仍為 v1）。converted 來自實際轉換集合，再讀取候選 JAR 核對 Native flags／Code／registration、VM stub／codeId／program pool 與 hash。Python reader 另行核對實際 JAR 及 receipt，錯配 artifact、錯轉換旗標與缺選取都失敗。explicit requested 是覆蓋率分母，不能改成成功數。候選通過驗證與 policy 才會原子替換 output；receipt 的 `validated-candidate` 只有配合 CLI exit 0 才代表提交成功。

T4 已完成 discovery 接受／拒絕逐列、穩定 policy／selection reason codes，explicit strict 缺漏仍拒絕。auto runtime 分列 injected-runtime／generated-pool 原身份，綁定實際 Native pass input JAR／class 與中間 program pool；不是只信 selection.resolved 或 converted N。

Native／VM 的原 caller JVM helpers 有 source／bridge identity、execution kind 與 Code hash。內部 candidate verifier 與獨立 Python reader 檢查 helper body／flags、原中間輸入、actual conversions 及拒絕後保留的 Java body；候選另經 JVM linkage／method metadata 驗證，不執行 initializer。23 個 report／CLI cases 包含 profile、critical、discovery、selection／policy 負例與六類偽造收據拒絕；51 contracts 通過。

Native receipt 明列 `single-artifact-and-loader/registration-checked`，執行時驗 target／NativeLoader 的 defining loader 與非空 CodeSource URL。混合 context 是註冊期拒絕，與 eligibility 拒絕分開；不是任意 loader 拓樸保證。critical 的最低 native-vm 與 profile contract 不變，P7 protection 仍 not-evaluated。詳細來源／工具／產物見 [歷史交付摘要](../P0-P1-REVIEW-ARCHIVE.md)。
