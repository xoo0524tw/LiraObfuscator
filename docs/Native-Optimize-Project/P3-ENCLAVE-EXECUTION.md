# P3+ Enclave-based Execution 可行性評估

最後更新：2026-11-17

## 1. 技術背景

### 1.1 Intel SGX (Software Guard Extensions)

**基本架構**
- 在 CPU 內建立隔離的記憶體區域（enclave），即使作業系統或 hypervisor 被攻破也無法存取
- 透過硬體層級的記憶體加密（Memory Encryption Engine, MEE）保護 enclave 內容
- 支援 remote attestation，可驗證 enclave 程式碼未被竄改

**主要限制**
- **記憶體配額**：SGX v1 最大 enclave 記憶體約 128 MB（實際可用更少，因 EPC (Enclave Page Cache) 受限）；SGX v2 雖支援動態記憶體管理，但仍有硬體限制
- **Syscall 限制**：enclave 內無法直接執行系統呼叫，必須透過 OCALL (Out Call) 跳出 enclave 執行，然後再跳回
- **執行緒模型**：enclave 內執行緒數量受 TCS (Thread Control Structure) 限制
- **效能開銷**：ECALL/OCALL 轉換成本約數千個 CPU cycles；EPC paging（當記憶體超出 EPC 容量）會導致嚴重效能下降

**SDK 支援**
- Intel SGX SDK (Linux/Windows)
- Rust SGX SDK (Fortanix、Apache Teaclave)
- Gramine (formerly Graphene-SGX)：可執行未修改的應用程式，但效能與安全性權衡

### 1.2 AMD SEV (Secure Encrypted Virtualization)

**基本架構**
- VM-level 保護：整個虛擬機器的記憶體被加密，hypervisor 無法存取
- SEV-ES (Encrypted State)：加密 CPU 暫存器狀態
- SEV-SNP (Secure Nested Paging)：防止 hypervisor 進行記憶體重映射攻擊，支援 attestation

**主要限制**
- **部署單位是 VM**：無法像 SGX 那樣保護單一 process 或 function
- **需要特定硬體與 hypervisor 支援**：EPYC 7xx2 系列以上，需配合支援的 KVM/QEMU 或雲端平台
- **I/O 路徑**：VM 與外部通訊仍需透過 hypervisor，需額外保護機制
- **啟動複雜度**：需要建立專用 VM image、配置 OVMF/UEFI、管理 attestation 金鑰

**適用場景**
- 雲端環境中整個應用程式需要保護，且無法信任雲端供應商
- 適合已容器化／VM 化的工作負載

## 2. 整合挑戰

### 2.1 JNI Callback 與 Enclave 邊界

**問題核心**
- 目前 vm-native 模式中，Native interpreter 透過 JNI 呼叫 Java 方法（例如：field access、virtual method lookup、exception handling）
- 如果 Native interpreter 位於 SGX enclave 內，這些 JNI callback 必須透過 OCALL 跳出 enclave，執行 Java 程式碼後再透過 ECALL 返回

**技術可行性**
- **SGX 模式**：可行，但每次 JNI callback 都需要 ECALL/OCALL 對，成本極高
  - Intel SGX SDK 支援定義 ECALL/OCALL 介面（EDL, Enclave Definition Language）
  - 需要將所有 JNI function pointer 包裝成 OCALL
  - JVM 本身在 enclave 外，只有 interpreter 邏輯在 enclave 內

- **AMD SEV 模式**：無此問題，因為整個 JVM process 都在 VM 內
  - 但代價是整個 JVM 都必須在加密 VM 中執行，無法只保護 interpreter

**實作影響**
- 需要重新設計 JNI 互動層，增加 ECALL/OCALL wrapper
- 無法使用直接 function pointer call，必須透過 edge call table
- Exception propagation 路徑變複雜（enclave 內無法直接處理 Java exception）

### 2.2 記憶體配額

**目前需求**
- 根據 P2-T3 診斷，vm-native 模式在遞迴深度測試中需要至少 1056k stack（Java 8）
- Native frame 在 C interpreter entry 至少 12,560 B，acquire 三層增加 37,680 B
- 完整工作集包含：program cache、adapter cache、frame arena、reference table（768 門檻）

**SGX 限制評估**
- SGX v1 EPC 約 128 MB，扣除系統開銷後可用約 90-100 MB
- 目前 vm-native 單一 Context 的記憶體用量（program state + adapter + frames）尚未有完整 profiling
- **假設情境**：10 個 concurrent contexts，每個 5 MB working set = 50 MB，理論上在 SGX v1 範圍內
- **風險**：EPC paging（當超出 EPC 容量時，需要換頁到 encrypted 記憶體）會導致 10-100 倍效能下降

**AMD SEV 限制評估**
- 無此問題，VM 記憶體配額可達 GB 等級

### 2.3 效能影響

**SGX Transition Overhead**
- 文獻數據：ECALL/OCALL 約 8,000-15,000 cycles（約 3-6 µs @ 2.5 GHz）
- 目前 vm-native 每次 method invocation 若有 JNI callback（field access、virtual lookup），就會產生至少 1 次 OCALL + 1 次 ECALL
- **最壞情況**：頻繁 callback 的方法（例如每次迴圈都讀取 field），效能下降可能達 10-50 倍

**AMD SEV Overhead**
- 記憶體加密／解密由硬體透明處理，效能影響約 1-5%（文獻數據）
- 但整個 JVM 必須在 VM 內，startup overhead 與資源隔離成本增加

**減緩策略**
- **Batch OCALL**：累積多個 JNI request，一次 OCALL 處理（但違反即時性）
- **Inline critical paths**：將高頻 callback 的邏輯內聯到 enclave 內（但增加 TCB）
- **Selective enclavization**：只有最敏感的 method 使用 enclave，其他維持 vm-native

## 3. 可行性評分

### 3.1 技術成熟度

| 層面 | Intel SGX | AMD SEV-SNP | 評分理由 |
|------|-----------|-------------|----------|
| **硬體可用性** | 中等 | 低 | SGX 在桌面／伺服器 CPU 較普遍（但 Intel 12 代後停止桌面支援）；SEV 限 EPYC |
| **SDK 成熟度** | 高 | 中等 | Intel SGX SDK 穩定；SEV 工具鏈仍在快速演進 |
| **語言支援** | 中等 | 高 | SGX 需額外 SDK 包裝；SEV 對 JVM 透明 |
| **Attestation** | 高 | 高 | 兩者都有完整 attestation 機制 |
| **除錯與診斷** | 低 | 中等 | SGX 除錯受限（simulation mode 不安全）；SEV 可在 VM 內正常除錯 |

### 3.2 部署複雜度

**Intel SGX**
- 使用者需要：
  - SGX-enabled CPU（Intel Xeon E 系列、部分 Core 系列；12 代後桌面版取消）
  - BIOS 啟用 SGX
  - 安裝 SGX driver 與 platform software (PSW)
  - 註冊 Intel Attestation Service（若需 remote attestation）
- **評估**：中小型企業部署門檻較高；雲端平台（Azure、Alibaba）有支援但選擇有限

**AMD SEV-SNP**
- 使用者需要：
  - AMD EPYC 7003 系列（Milan）以上
  - 支援的 hypervisor（KVM/QEMU、Azure Confidential VM）
  - 建立專用 VM image 與啟動流程
- **評估**：部署複雜度更高，但適合雲端原生架構

### 3.3 實際安全增益

**攻擊面分析**
- **當前 vm-native 的弱點**（無 enclave）：
  - 記憶體 dump 可擷取 decrypted program bytecode 與 runtime state
  - Debugger attach 可觀察 interpreter execution
  - Dynamic instrumentation (e.g., Frida) 可 hook JNI calls

- **SGX 增益**：
  - **保護範圍**：Enclave 內的 program representation、interpreter state 與 critical data
  - **仍暴露**：JNI callback 的參數與返回值（在 OCALL 時可被攔截）、Java heap objects（在 enclave 外）、JVM 內部狀態
  - **結論**：只能保護 interpreter 邏輯與 enclave 內資料，無法保護整個 Java application

- **SEV 增益**：
  - **保護範圍**：整個 VM 的記憶體，包含 JVM heap 與所有 runtime state
  - **仍暴露**：VM I/O（網路、磁碟），需額外加密；VM image 本身需 measured boot
  - **結論**：更全面的保護，但部署與管理成本高

**威脅模型匹配度**
- **Scenario A**：防止終端使用者進行 memory dump 與 debugging
  - SGX：有效，但 OCALL 參數仍可攔截
  - SEV：不適用（終端使用者就是 VM owner）
  
- **Scenario B**：雲端執行時防止雲端供應商窺探
  - SGX：部分有效（JVM 互動仍暴露）
  - SEV：有效，專為此場景設計

## 4. 建議時程與優先級

### 4.1 短期（P5-P6）：不建議

**理由**
1. **成本效益比低**：enclave 整合需大幅重構 JNI 層與記憶體管理，但對目前威脅模型的增益有限
2. **效能風險**：頻繁 ECALL/OCALL 可能抵銷 P2-P4 的效能優化成果
3. **硬體依賴**：限制目標客群（Intel 12 代後桌面 CPU 無 SGX）

### 4.2 中期（P7-P8）：選擇性研究

**條件觸發**
- 若 P7 防護評估顯示 memory dump 與 debugger attach 為主要突破路徑
- 且使用者明確要求雲端執行場景的保護

**建議路徑**
- **Intel SGX**：
  - 先實作 minimal enclave：只保護最敏感的 crypto 與 integrity check 邏輯（不是整個 interpreter）
  - 使用 Gramine 快速驗證可行性（但 Gramine overhead 可能不適合 production）
  - 評估 Rust SGX SDK（Fortanix EDP）作為更安全的實作語言

- **AMD SEV**：
  - 若目標是雲端場景，直接建議使用 Azure Confidential VM 或 AWS Nitro Enclaves（更成熟）
  - 不自行維護 SEV VM image 與 attestation infrastructure

### 4.3 長期（P9+）：觀望技術演進

**技術追蹤**
- **Intel TDX (Trust Domain Extensions)**：SGX 的 VM-level 繼任者，預計更易用
- **Arm CCA (Confidential Compute Architecture)**：若目標平台包含 ARM server
- **RISC-V Keystone**：開放架構的 TEE，長期值得關注

**標準化趨勢**
- Confidential Computing Consortium 正在推動跨平台 attestation 標準
- 若未來 JVM 本身整合 TEE 支援（如 OpenJDK Project Panama），可直接受惠

## 5. 替代方案評估

### 5.1 Software-based Obfuscation Enhancement（繼續深化目前路線）

**優勢**
- 無硬體依賴，所有平台適用
- 效能可控，不受 enclave transition overhead 影響
- 可與其他保護機制組合（加密、完整性檢查）

**方向**
- P3-P4 的 IR 優化與 register allocation：減少可觀察的中間狀態
- P7 的 multi-seed diversification：增加靜態分析與動態追蹤成本
- P8 的 AOT regions：減少 runtime 可觀察的轉換行為

### 5.2 Hybrid Approach：Critical Path Enclavization

**設計**
- 只將 crypto key derivation、integrity check、anti-debug logic 放入 enclave
- Interpreter 主體仍在 normal mode，但關鍵決策（是否繼續執行）由 enclave 控制
- 減少 ECALL/OCALL 頻率（只在 program load、定期 heartbeat 時呼叫）

**可行性**
- 技術上可行，但需要精確設計信任邊界
- 若 attacker 可繞過 enclave check（例如 patch ECALL site），保護失效
- 需要與 P7 的 runtime integrity 機制整合

## 6. 結論與建議

### 6.1 核心結論

1. **技術可行但成本高**：將 native interpreter 放入 SGX enclave 在技術上可行，但需要大幅重構 JNI 互動層
2. **效能影響顯著**：頻繁 JNI callback 的場景，效能下降可能達 10-50 倍
3. **安全增益有限**：只能保護 enclave 內部分，無法保護整個 Java application
4. **硬體依賴嚴重**：Intel 桌面 CPU 停止 SGX 支援，AMD SEV 僅限 server

### 6.2 建議行動

**P5-P6 階段**
- ❌ 不投入 enclave 整合
- ✅ 專注於 IR 優化、register allocation 與 software-based protection

**P7 階段**
- ✅ 完成 runtime integrity、anti-debug 與 diversification
- ⚠️ 若防護評估發現 memory dump 為主要威脅，考慮 minimal enclave (crypto + integrity only)

**P8+ 階段**
- ⏸️ 觀望 Intel TDX、Arm CCA 等下一代 TEE 技術
- 🔍 追蹤 JVM 生態對 Confidential Computing 的原生支援

**特定場景例外**
- 若使用者明確要求雲端執行保護，且願意接受部署複雜度，可評估 **AMD SEV + Azure Confidential VM** 或 **AWS Nitro Enclaves**（不自建 infrastructure）

### 6.3 技術債務風險

若決定在 P7-P8 實驗 enclave：
- 需要維護兩套 runtime（enclave / non-enclave）
- 測試矩陣複雜度倍增（需要 SGX hardware mode 測試）
- 回滾策略需包含 enclave removal path

---

## 附錄 A：參考資料

### 學術文獻
- Costan, V., & Devadas, S. (2016). "Intel SGX Explained." *IACR Cryptology ePrint Archive*.
- Bailleu, M., et al. (2021). "Avocado: A Secure In-Memory Distributed Storage System." *USENIX ATC*.
- AMD (2020). "SEV-SNP: Strengthening VM Isolation with Integrity Protection and More."

### 工業實踐
- Intel SGX SDK Documentation: https://github.com/intel/linux-sgx
- Gramine (formerly Graphene-SGX): https://github.com/gramineproject/gramine
- Azure Confidential Computing: https://azure.microsoft.com/en-us/solutions/confidential-compute/
- Fortanix Runtime Encryption: https://www.fortanix.com/

### 效能基準
- Weisse, O., et al. (2018). "Foreshadow: Extracting the Keys to the Intel SGX Kingdom with Transient Out-of-Order Execution." *USENIX Security*.
- Bailleu, M., et al. (2019). "SPEICHER: Securing LSM-based Key-Value Stores using Shielded Execution." *FAST*.

---

**文件版本**: 1.0  
**建立日期**: 2026-11-17  
**下次審查**: P7 防護評估完成後
