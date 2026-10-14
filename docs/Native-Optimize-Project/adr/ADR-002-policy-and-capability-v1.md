# Policy／capability v1 契約

狀態：已實作，驗證範圍見收尾結果。schema 為 `facet-policy/1`，規範檔為 `schemas/policy-v1.schema.json`。本 ADR 固定原輸入的方法／region 契約；P3 的 IR provenance 與衍生政策傳遞尚未實作。

政策綁定整份輸入 JAR 的 SHA-256，方法使用精確的 `owner#name#descriptor`。重複 JSON key、未知欄位／版本、錯誤 descriptor、重複 region／方法及過期 input hash 都會拒絕。跨 region 同時保留所有最低要求，allowed backend 取交集；空交集拒絕。`critical` 的最低後端固定為 `native-vm`，目前沒有任何實際後端能滿足它。`--vm-nativeize-runtime` 的部分 Native 化仍是 `java-vm`，不能滿足 critical。protected／critical 另需固定的 `--profile` 契約。

`--policy`、`--profile`、`--report` 與 `--classpath` 都由 Main 接收。未帶 policy 的舊流程標為 `legacy-validation-unbound`，只有功能測試用途，不形成強防護承諾。需要依賴的原始 class 會先在隔離 loader 中連結／驗證，過程不執行 `<clinit>`；缺依賴須補 `--classpath`，屬基礎設施失敗，不能算能力拒絕。ASM 9.8 的資料流檢查再核對原始 stack／locals，避免移除 Code 後放過偽造容量及非法分支。這不是新的 IR verifier。

已知能力拒絕使用 `CapabilityRejected`，區分 backend、eligibility phase、精確 identity 與 reason code。internal error、compiler／resource／class 缺失及未知 CLI 不使用這個型別。VM 不支援的 monitor、兩後端的 signature-polymorphic、caller／Lookup 身分不能保留的呼叫明確拒絕；synchronized target 只經 JVM 方法入口，沒有 internal／AOT body-call 路徑。

conversion receipt 為 `facet-conversion/1`。converted 來自實際轉換集合，再讀取候選 JAR 核對 Native flags／Code／registration、VM stub／codeId／program pool 與 hash。Python reader 另行核對實際 JAR 及 receipt，錯配 artifact、錯轉換旗標與缺選取都失敗。explicit requested 是覆蓋率分母，不能改成成功數。候選通過驗證與 policy 才會原子替換 output；receipt 的 `validated-candidate` 只有配合 CLI exit 0 才代表提交成功。

目前 explicit selection 的正負例已驗證；annotation discovery 的拒絕仍有部分只在 skipped log，auto runtime 的完整來源命名／中間輸入 hash 還可補強。這些限制列為 P1-T4 的剩餘工作，不把機讀報告的初版當成全部完成。
