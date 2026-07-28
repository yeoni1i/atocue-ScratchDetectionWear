<div align="center">

# ⌚ AtoCue Scratch Detection Wear

### 갤럭시 워치에서 긁음 움직임을 감지하고 하나의 의미 있는 이벤트로 만드는 온디바이스 앱

![Wear OS](https://img.shields.io/badge/Wear%20OS-Galaxy%20Watch-4285F4?style=for-the-badge&logo=wearos&logoColor=white)
![On Device](https://img.shields.io/badge/On--Device-TFLite-FF8A00?style=for-the-badge&logo=tensorflow&logoColor=white)
![Privacy](https://img.shields.io/badge/Privacy-Raw%20Sensor%20Local-16A085?style=for-the-badge)
![Offline](https://img.shields.io/badge/Offline-First-7C5CFC?style=for-the-badge)

**📡 센서를 읽고　🧠 워치에서 판단하고　🫳 사소한 움직임은 걸러내기**

</div>

---

## 🌱 이 앱의 역할

워치의 가속도계와 자이로스코프는 사용자의 모든 손목 움직임을 감지합니다. 하지만 손목이 움직였다고 해서 모두 긁음은 아닙니다.

| 🤏 사소한 움직임 | 🪥 반복적인 일상 동작 | 🩹 실제 긁음 |
|---|---|---|
| 소매 정리, 손목 털기, 물건 집기 | 타이핑, 양치, 설거지, 박수 | 일정 시간 반복되는 긁기 패턴 |
| 단발성 확률 스파이크 | 긁음과 비슷한 주파수 가능 | 연속성·회전·강도가 함께 나타남 |

이 프로젝트는 센서 값 하나나 단일 추론 결과만으로 진동하지 않습니다. TFLite 모델의 확률을 시간의 흐름으로 관찰하고, 충분히 연속적인 움직임만 긁음 이벤트로 확정합니다.

---

## 🧊 온디바이스 감지 흐름

```text
┌──────────────────────────────────────────────────────────┐
│  ⌚ Galaxy Watch IMU                                    │
│  가속도 3축 + 자이로 3축 · 약 50Hz                        │
└────────────────────────┬─────────────────────────────────┘
                         ▼
┌──────────────────────────────────────────────────────────┐
│  🪟 Sliding Window                                      │
│  2초 구간 · 1초 간격 · 50개 통계 특징                     │
└────────────────────────┬─────────────────────────────────┘
                         ▼
┌──────────────────────────────────────────────────────────┐
│  🧠 TFLite Inference                                    │
│  특징 정규화 · 긁음 확률 계산                              │
└────────────────────────┬─────────────────────────────────┘
                         ▼
┌──────────────────────────────────────────────────────────┐
│  🚦 Scratch Event Detector                              │
│  연속성 · 최소 지속시간 · 히스테리시스                      │
└───────────────┬──────────────────────────┬───────────────┘
                ▼                          ▼
         🫳 햅틱 개입                📦 이벤트 완성
                                    서버 동기화 대상
```

---

## 🚦 단일 예측이 아닌 상태 머신

```text
       0.70 이상
  💤 IDLE ─────────▶ 👀 CANDIDATE
    ▲                    │
    │ 기준 미달           │ 2회 연속 + 최소 2초
    │                    ▼
    └─────────────── 🩹 ACTIVE
                          │
                          │ 0.45 미만 3회 연속
                          ▼
                     ✅ COMPLETED
```

### 왜 두 개의 임계값을 사용할까요?

- `open threshold`는 이벤트를 시작하는 높은 기준입니다.
- `close threshold`는 이미 시작된 이벤트가 작은 확률 변화로 끊어지지 않게 하는 낮은 기준입니다.
- 두 기준 사이의 간격이 흔들림을 흡수해 안정적인 이벤트 경계를 만듭니다.

```text
0.18 → 0.76 → 0.31
       높은 값 1회
       결과: 일상 동작으로 복귀

0.21 → 0.78 → 0.84 → 0.68 → 0.61
       높은 값 2회 연속
       결과: 긁음 이벤트 시작
```

---

## 🎛️ 감지 정책 스티커

| 스티커 | 정책 | 기본값 |
|---|---|---:|
| 🚪 **Open Gate** | 긁음 후보를 시작하는 확률 | `0.70` |
| 🧷 **Keep Alive** | 열린 이벤트를 유지하는 확률 | `0.45` |
| ✌️ **Double Check** | 이벤트 시작에 필요한 연속 윈도우 | `2회` |
| 🧊 **Calm Down** | 이벤트 종료에 필요한 낮은 윈도우 | `3회` |
| ⏱️ **Minimum Time** | 너무 짧은 움직임을 제거하는 시간 | `2초` |
| 🔕 **Haptic Cooldown** | 반복 진동으로 인한 피로 방지 | `5분` |

정책은 [scratch_binary_config.json](app/src/main/assets/scratch_binary_config.json)에서 모델을 다시 빌드하지 않고 조정할 수 있습니다.

---

## 📦 완성되는 긁음 이벤트

서버에는 매 센서 샘플이 아니라 상태 머신에서 확정된 이벤트를 전달합니다.

```text
ScratchEvent
├─ clientEventId   워치에서 생성한 이벤트 식별자
├─ startTimeMs     긁음 시작 시각
├─ endTimeMs       긁음 종료 시각
├─ durationMs      지속시간
├─ intensity       1~5 단계 강도
├─ confidence      이벤트 평균 신뢰도
└─ windowCount     이벤트를 구성한 유효 윈도우 수
```

이벤트 식별자를 워치에서 생성하므로 네트워크가 끊겨도 기록을 이어갈 수 있고, 재전송 시 서버가 같은 이벤트를 중복 저장하지 않을 수 있습니다.

---

## 🛡️ 프라이버시 설계

| 원칙 | 설명 |
|---|---|
| 🔒 **Local First** | 원시 IMU는 기본적으로 워치 내부에서만 처리합니다. |
| 🧠 **Decision on Device** | 긁음 여부는 네트워크 없이 워치에서 판단합니다. |
| 📦 **Event Only** | 서버에는 확정된 이벤트 요약만 전달합니다. |
| 🙋 **Consent for Raw Data** | 학습용 원시 구간은 별도 동의가 있을 때만 사용합니다. |
| 📴 **Offline Safe** | 연결이 끊겨도 감지 자체는 계속 동작하도록 설계합니다. |

---

## 🧪 오탐을 줄이기 위한 데이터

긁음 모델은 긁음 데이터만 많이 학습한다고 좋아지지 않습니다. 긁음과 비슷하지만 긁음이 아닌 행동을 충분히 보여줘야 합니다.

### 현재 수집 대상

`팔 긁기` · `목 긁기` · `다리 긁기` · `얼굴 긁기` · `걷기` · `앉기` · `타이핑` · `휴대폰 사용` · `얼굴 만지기`

### 추가해야 할 Hard Negative

`양치` · `설거지` · `박수` · `머리 감기` · `옷 갈아입기` · `수건 사용` · `마우스 조작` · `수면 중 뒤척임` · `머리카락 정리` · `워치 위치 조절`

> 동일한 CSV를 복제하는 것은 새로운 행동을 수집한 것이 아닙니다.  
> 서로 다른 사용자·착용 위치·세기·시간대에서 실제 동작 다양성을 확보해야 합니다.

---

## 🧭 현재 구현 단계

| 영역 | 상태 |
|---|---|
| 가속도·자이로 수집 | 🟢 구현 |
| 2초 슬라이딩 윈도우 | 🟢 구현 |
| 특징 추출·정규화 | 🟢 구현 |
| TFLite 온디바이스 추론 | 🟢 구현 |
| 히스테리시스 상태 머신 | 🟢 구현 |
| 최소 지속시간·이벤트 완성 | 🟢 구현 |
| 햅틱 쿨다운 | 🟢 구현 |
| 상태 머신 단위 테스트 | 🟢 작성 |
| Galaxy Watch 실기기 검증 | 🟡 필요 |
| 백그라운드 상시 감지 | 🟡 다음 단계 |
| Room 72시간 로컬 버퍼 | 🟡 다음 단계 |
| 폰·서버 ACK 동기화 | 🟡 다음 단계 |

---

## 🗂️ 책임 분리 방향

```text
presentation/
└─ MainActivity                 화면과 사용자 제어

detection/
└─ ScratchEventDetector         히스테리시스와 이벤트 확정

다음 단계
├─ ScratchInferenceEngine       특징 추출과 TFLite 실행
├─ ScratchDetectionService      백그라운드 센서 수집
├─ ScratchEventRepository       Room 이벤트 보관
└─ ScratchSyncWorker            ACK 기반 서버 동기화
```

`MainActivity`에 기능을 계속 추가하기보다 감지, 추론, 저장, 동기화를 독립적으로 분리해 각각 테스트할 수 있는 구조를 지향합니다.

---

## ✅ 검증 상태

상태 머신 테스트는 다음 상황을 다룹니다.

- 한 번만 높은 확률이 나온 경우 이벤트가 시작되지 않음
- 높은 확률이 연속되면 이벤트가 시작됨
- 열린 이벤트는 두 임계값 사이에서 유지됨
- 낮은 확률이 3회 연속되면 하나의 이벤트로 종료됨

현재 개발 환경에는 Android SDK 경로가 설정되어 있지 않아 Gradle 테스트 실행은 보류된 상태입니다.

```text
SDK location not found
ANDROID_HOME 또는 local.properties의 sdk.dir 설정 필요
```

Android SDK 연결 후 확인할 명령:

```shell
gradlew.bat testDebugUnitTest
gradlew.bat assembleDebug
```

---

<div align="center">

### ⌚ AtoCue

**모든 손목 움직임에 반응하지 않고,  
충분한 근거가 모였을 때만 조용히 알려주는 워치**

![State Machine](https://img.shields.io/badge/Detection-Hysteresis-5B7CFA?style=flat-square)
![Haptic](https://img.shields.io/badge/Haptic-Event%20Start%20Only-E07A5F?style=flat-square)
![Raw IMU](https://img.shields.io/badge/Raw%20IMU-Local-2A9D8F?style=flat-square)

</div>
