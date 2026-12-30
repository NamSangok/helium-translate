# Helium 통역 (Gemini Helium + Gemini Live 실시간 대화 번역 Android 앱)

**Gemini Helium (`gemini-helium`)** Interactions API와 **Gemini Live Translate (`gemini-4-live-translate`)** 실시간 음성 API를 결합한 5개국어 Android 통역 앱입니다.

## 주요 기능

- **5개국어 자유 조합**: 한국어 (`ko-KR`), 영어 (`en-US`), 스페인어 (`es-ES`), 일본어 (`ja-JP`), 중국어 (`zh-CN`)
- **3가지 실시간 통역 모드**:
  1. **대화 모드 (Gemini Helium)**: `POST /v1/interactions` (`model: "gemini-helium"`, `stream: true`, `thinking_level: "low"`) 실시간 SSE 스트리밍 번역, `previous_interaction_id` 문맥 유지, 말투 선택(`자연스럽게` / `정중하게` / `친근하게`), 발음 가이드(히라가나·로마자·병음), 음성 인식(STT) + 자동 TTS
  2. **1:1 대면 모드**: 화면 상하 분할 + 상단 180° 회전 토글로 마주 앉은 상대방과 바로 대화
  3. **Live 음성 직접 통역 모드 (Gemini Live)**: `BidiGenerateContent` WebSocket (`v1beta`, `models/gemini-4-live-translate`)으로 16kHz PCM 마이크 입력을 실시간 24kHz PCM 통역 음성으로 바로 출력(원본 화자 목소리 복제 또는 `Fola` 프리셋 음성 선택 가능)
- **번역 기록 영구 저장**: 완료된 모든 번역(Helium / Live / 오프라인 문구)을 기기 내부 JSON 저장소에 자동 보관, 검색·복원·재재생·삭제 지원
- **오프라인 즐겨찾기 & 필수 문구집**: 5개국어 20종 여행·일상 필수 문구(인사, 식당, 교통, 쇼핑, 긴급) 내장 + 대화 말풍선 별표(★) 즐겨찾기, 인터넷 없이도 오프라인 TTS로 즉시 발화

## 빌드 및 실행 방법

1. **API 키 설정** (둘 중 하나 선택):
   - 앱 실행 후 우측 상단 **설정(⚙️)**에서 Google AI Studio(`https://aistudio.google.com/apikey`)에서 발급받은 Gemini API 키 입력
   - 또는 `local.properties`에 아래 한 줄 추가 후 빌드:
     ```properties
     GEMINI_API_KEY=your_api_key_here
     ```
2. **테스트 및 APK 빌드**:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
   생성된 APK 위치: `app/build/outputs/apk/debug/app-debug.apk`
