"""Minimal localisation for the MiatOff builder window.

English is the source language: every string in the code stays English, and t()
looks it up in the Korean table when Korean is active. Anything not in the
table is shown in English, so a missing translation can never break the tool.
The language comes from MIATOFF_LANG (ko/en), else the system locale.

Only the PC builder is localised. The dialogs shown in the car stay English:
their button labels are matched by the installer logic, and Hangul rendering
by the head unit's dialog font is unverified.

SPDX-License-Identifier: GPL-3.0-or-later
"""
import locale
import os
import re

_language = None


def language() -> str:
    global _language
    if _language is None:
        env = os.environ.get("MIATOFF_LANG", "").strip().lower()
        if env:
            _language = "ko" if env.startswith("ko") else "en"
        else:
            try:
                name = (locale.getlocale()[0] or "")
            except (ValueError, locale.Error):
                name = ""
            name = name or os.environ.get("LANG", "") or os.environ.get("LC_ALL", "")
            _language = "ko" if name.lower().startswith(("ko", "korean")) else "en"
    return _language


def set_language(lang: str) -> None:
    global _language
    _language = "ko" if (lang or "").lower().startswith("ko") else "en"


_PREFIXES = ("✓  ", "✕  ", "!  ", "•  ", "✓ ", "✕ ")


def t(text):
    """Translate one user-visible string; English fallback for anything unknown."""
    if not isinstance(text, str) or not text or language() != "ko":
        return text
    for prefix in _PREFIXES:
        if text.startswith(prefix):
            return prefix + t(text[len(prefix):])
    if text in KO:
        return KO[text]
    for pattern, replacement in PATTERNS:
        match = pattern.match(text)
        if match:
            return match.expand(replacement)
    return text


KO = {
    # frame / navigation
    "Mazda Connect tweaks": "Mazda Connect 트윅",
    "Prepare USB": "USB 준비",
    "Check your car": "차량 확인",
    "Choose tweaks": "트윅 선택",
    "Review and prepare": "검토 및 준비",
    "Design your Meters": "Meters 디자인",
    "Design your menu": "메뉴 디자인",
    "Experimental. Nothing here is guaranteed to work on your car.":
        "실험 단계입니다. 이 차량에서 동작한다는 보장은 없습니다.",
    "Back": "뒤로",
    "Continue": "계속",
    "Prepare USB ": "USB 준비",
    "Prepare again": "다시 준비",
    "No USB stick found": "USB 스틱이 없습니다",
    "MiatOff is still working with the USB stick. Wait until it has finished, then close the window.":
        "MiatOff가 아직 USB 스틱 작업 중입니다. 끝날 때까지 기다린 뒤 창을 닫으세요.",
    # step 1
    "Prepare your USB stick": "USB 스틱 준비",
    "MiatOff puts everything on one USB stick that you carry to the car. Nothing is installed on this computer.":
        "MiatOff는 필요한 모든 것을 차량으로 가져갈 USB 스틱 하나에 담습니다. 이 컴퓨터에는 아무것도 설치되지 않습니다.",
    "Will this work on my car?": "내 차량에서 동작하나요?",
    "MiatOff is for Mazda Connect on firmware 74.00.324. It is built and tried on the Mazda MX-5 ND "
    "(ND1 and ND2). Other cars with the same head unit (Mazda2, Mazda3, Mazda6, CX-3, CX-5, CX-8, CX-9 "
    "and the Fiat / Abarth 124 Spider) can use it too — owners report it working on 2017 Mazda3 and "
    "2017 Mazda6 cars (untested on the rest). It is not for the MX-5 ND3 or other firmware. You do not "
    "need to know your firmware version: the next step checks your car and changes nothing it does not "
    "recognise.":
        "MiatOff는 펌웨어 74.00.324의 Mazda Connect용입니다. Mazda MX-5 ND(ND1, ND2)에서 만들고 시험했습니다. "
        "같은 헤드유닛을 쓰는 다른 차량(Mazda2, Mazda3, Mazda6, CX-3, CX-5, CX-8, CX-9, Fiat/Abarth 124 Spider)도 "
        "사용할 수 있으며, 2017년식 Mazda3와 Mazda6에서 동작한다는 보고가 있습니다(나머지는 미시험). MX-5 ND3나 "
        "다른 펌웨어용이 아닙니다. 펌웨어 버전을 몰라도 됩니다. 다음 단계에서 차량을 확인하고, 인식하지 못하는 "
        "것은 바꾸지 않습니다.",
    "Your USB stick": "USB 스틱",
    "Refresh": "새로고침",
    "Name": "이름", "Size": "크기", "Free space": "여유 공간", "Format": "포맷",
    "Partition table": "파티션 테이블", "Connection": "연결",
    "Unknown": "알 수 없음", "No name": "이름 없음", "None": "없음", "Not USB": "USB 아님",
    "How to make a stick suitable": "사용 가능한 스틱 만드는 법",
    "The car reads one FAT32 partition on an MBR stick. MiatOff never formats a drive; use the tools of your computer.\n\n":
        "차량은 MBR 스틱의 FAT32 파티션 하나를 읽습니다. MiatOff는 드라이브를 포맷하지 않으니 컴퓨터의 도구를 사용하세요.\n\n",
    "Use at your own risk. Changing the head unit can leave it unusable. MiatOff refuses files it does "
    "not recognise and can restore every change, but it is experimental software.":
        "사용자 책임 하에 사용하세요. 헤드유닛을 바꾸면 사용할 수 없게 될 수 있습니다. MiatOff는 인식하지 못하는 "
        "파일을 거부하고 모든 변경을 되돌릴 수 있지만, 실험적인 소프트웨어입니다.",
    "No USB stick found. Plug one in and it appears here.": "USB 스틱이 없습니다. 꽂으면 여기에 표시됩니다.",
    "Ready for the car: FAT32, MBR.": "차량 사용 준비 완료: FAT32, MBR.",
    "  (not usable)": "  (사용 불가)",
    # format help (stickflow.format_help)
    "1. Open Disk Utility and choose View > Show All Devices.\n"
    "2. Select the USB drive itself (the top line), not the volume below it, and press Erase.\n"
    "3. Choose format MS-DOS (FAT) and scheme Master Boot Record.\n"
    "Erasing deletes everything on the stick.":
        "1. 디스크 유틸리티를 열고 보기 > 모든 기기 보기를 선택하세요.\n"
        "2. 아래 볼륨이 아닌 USB 드라이브 자체(맨 위 줄)를 선택하고 지우기를 누르세요.\n"
        "3. 포맷은 MS-DOS(FAT), 설계는 마스터 부트 레코드를 선택하세요.\n"
        "지우면 스틱의 모든 내용이 삭제됩니다.",
    "1. Open Disks (GNOME Disks) and select the USB drive.\n"
    "2. In the drive's menu choose Format Disk, with partitioning Compatible with all systems (MBR/DOS).\n"
    "3. Create one partition, type FAT.\n"
    "Formatting deletes everything on the stick.":
        "1. 디스크(GNOME Disks)를 열고 USB 드라이브를 선택하세요.\n"
        "2. 드라이브 메뉴에서 디스크 포맷을 선택하고 파티션은 모든 시스템과 호환(MBR/DOS)으로 하세요.\n"
        "3. FAT 형식 파티션을 하나 만드세요.\n"
        "포맷하면 스틱의 모든 내용이 삭제됩니다.",
    "1. In File Explorer, right-click the USB drive and choose Format.\n"
    "2. Choose file system FAT32 and press Start.\n"
    "If FAT32 is not offered (sticks over 32 GB) or the stick uses GPT, open Disk Management: delete its volume, "
    "use Convert to MBR Disk if offered, and create a new volume of 32 GB or less formatted FAT32. "
    "A bigger stick already formatted FAT32 with another tool works as it is.\n"
    "Formatting deletes everything on the stick.":
        "1. 파일 탐색기에서 USB 드라이브를 우클릭하고 포맷을 선택하세요.\n"
        "2. 파일 시스템 FAT32를 선택하고 시작을 누르세요.\n"
        "FAT32가 없거나(32GB 초과 스틱) GPT를 쓰는 스틱이면 디스크 관리를 여세요. 볼륨을 삭제하고, MBR 디스크로 "
        "변환이 있으면 사용한 뒤, 32GB 이하 새 볼륨을 FAT32로 포맷해 만드세요. 다른 도구로 이미 FAT32 포맷된 "
        "큰 스틱은 그대로 동작합니다.\n"
        "포맷하면 스틱의 모든 내용이 삭제됩니다.",
    # step 2
    "A read-only check that compares your car with the versions MiatOff knows. It changes nothing on the car.":
        "차량을 MiatOff가 아는 버전과 비교하는 읽기 전용 확인입니다. 차량의 어떤 것도 바꾸지 않습니다.",
    "1.  Make the check stick": "1.  확인용 스틱 만들기",
    "Writes the small read-only check to the USB stick.": "작은 읽기 전용 확인 프로그램을 USB 스틱에 씁니다.",
    "Make check stick": "확인용 스틱 만들기",
    "Verify stick": "스틱 검증",
    "2.  Run it in the car": "2.  차량에서 실행",
    "Start the engine and wait for the home screen.": "시동을 걸고 홈 화면이 나올 때까지 기다리세요.",
    "Plug the stick into the car's USB hub.": "스틱을 차량 USB 허브에 꽂으세요.",
    "When the dialog appears, choose FULL. It takes a few minutes.":
        "대화상자가 나타나면 FULL을 선택하세요. 몇 분 걸립니다.",
    "When it says it has finished, unplug the stick and bring it back here.":
        "완료됐다고 나오면 스틱을 뽑아 여기로 가져오세요.",
    "Never confirm a Mazda software update screen. If one appears, cancel and remove the stick.":
        "Mazda 소프트웨어 업데이트 화면은 절대 확인하지 마세요. 나타나면 취소하고 스틱을 제거하세요.",
    "3.  Read the results": "3.  결과 읽기",
    "Plug the stick back in, then read the results. You can also do this after restarting MiatOff.":
        "스틱을 다시 꽂고 결과를 읽으세요. MiatOff를 재시작한 뒤에도 할 수 있습니다.",
    "Read check results": "확인 결과 읽기",
    "Technical details": "기술 세부정보",
    "Copy report": "보고서 복사",
    "Save to stick": "스틱에 저장",
    "No results read yet.": "아직 읽은 결과가 없습니다.",
    "Back from the car? Explain what happened": "차량에서 돌아왔나요? 무슨 일이 있었는지 설명",
    "Plug in a stick that was used in the car, a check stick or an install stick. MiatOff reads "
    "its log and says in plain words what happened and what to do next. Nothing on the stick is changed.":
        "차량에서 사용한 스틱(확인용 또는 설치용)을 꽂으세요. MiatOff가 로그를 읽고 무슨 일이 있었는지와 다음에 "
        "할 일을 쉬운 말로 알려줍니다. 스틱의 내용은 바뀌지 않습니다.",
    "Explain this stick": "이 스틱 설명",
    "Copy": "복사",
    "What to do": "할 일",
    "Copied. Paste it in a GitHub issue, together with the log from the stick, if you want support.":
        "복사했습니다. 지원을 원하면 스틱의 로그와 함께 GitHub 이슈에 붙여넣으세요.",
    "This stick holds a finished check. Read the results below.":
        "이 스틱에 완료된 확인 결과가 있습니다. 아래 결과를 읽으세요.",
    "Reading the stick…": "스틱 읽는 중…",
    "Reading the check results…": "확인 결과 읽는 중…",
    "Report copied. Paste it in a GitHub issue if you want support for a new firmware.":
        "보고서를 복사했습니다. 새 펌웨어 지원을 원하면 GitHub 이슈에 붙여넣으세요.",
    # check summary / gates (stickflow)
    "Your car can be tweaked": "이 차량에 트윅을 적용할 수 있습니다",
    "Every check passed. Continue to choose your tweaks. The car checks each file again before changing it.":
        "모든 확인을 통과했습니다. 계속해서 트윅을 선택하세요. 차량은 바꾸기 전에 각 파일을 다시 확인합니다.",
    "MiatOff cannot change this car": "MiatOff가 이 차량을 바꿀 수 없습니다",
    "The installer on the car would refuse to run, so nothing can be changed. The technical details "
    "below can help if you want to ask for support.":
        "차량의 설치 프로그램이 실행을 거부하므로 아무것도 바꿀 수 없습니다. 지원을 요청하려면 아래 기술 "
        "세부정보가 도움이 됩니다.",
    "The check is not complete": "확인이 완료되지 않았습니다",
    "Some checks need a full read of the car. Make the check stick again, choose FULL in the car and read "
    "the result again.":
        "일부 확인은 차량 전체 읽기가 필요합니다. 확인용 스틱을 다시 만들고 차량에서 FULL을 선택한 뒤 결과를 "
        "다시 읽으세요.",
    "The car's firmware is not the version MiatOff supports.":
        "차량 펌웨어가 MiatOff가 지원하는 버전이 아닙니다.",
    "The Android Auto library on the car is a version MiatOff does not know.":
        "차량의 Android Auto 라이브러리가 MiatOff가 모르는 버전입니다.",
    "The Android Auto service on the car is a version MiatOff does not know.":
        "차량의 Android Auto 서비스가 MiatOff가 모르는 버전입니다.",
    "The car starts its services in a way MiatOff does not know.":
        "차량이 MiatOff가 모르는 방식으로 서비스를 시작합니다.",
    "A storage area MiatOff needs on the car is read-only.":
        "MiatOff가 차량에서 필요로 하는 저장 영역이 읽기 전용입니다.",
    "The car has no tool to verify files, so MiatOff would refuse to change it.":
        "차량에 파일 검증 도구가 없어 MiatOff가 변경을 거부합니다.",
    "Another modification is already active on the car.": "다른 개조가 이미 차량에서 활성화돼 있습니다.",
    "Available": "사용 가능", "Installed": "설치됨", "Partly installed": "부분 설치됨",
    "Not possible": "불가능", "Not checked": "확인 안 함",
    # step 3: components (stickflow.COMPONENTS)
    "Touch": "터치", "Startup": "시작", "Interface": "인터페이스",
    "Touch while driving": "주행 중 터치",
    "Touchscreen works in the Mazda menus while the car moves (TouchTune).":
        "차량이 움직이는 동안 Mazda 메뉴에서 터치스크린이 동작합니다(TouchTune).",
    "Touch in Android Auto": "Android Auto 터치",
    "Tap, swipe and drag in Android Auto. Needs TouchTune for use while driving.":
        "Android Auto에서 탭, 스와이프, 드래그. 주행 중 사용하려면 TouchTune이 필요합니다.",
    "DVD and TV": "DVD 및 TV",
    "Stop the DVD player and TV tuner from starting at boot.": "부팅 시 DVD 플레이어와 TV 튜너가 시작되지 않게 합니다.",
    "Stop SiriusXM (North America only) from starting at boot.": "부팅 시 SiriusXM(북미 전용)이 시작되지 않게 합니다.",
    "Stop Pandora from starting at boot.": "부팅 시 Pandora가 시작되지 않게 합니다.",
    "Stop Stitcher from starting at boot.": "부팅 시 Stitcher가 시작되지 않게 합니다.",
    "Stop Aha from starting at boot. Three boot stages are re-pointed so voice and calls still start.":
        "부팅 시 Aha가 시작되지 않게 합니다. 음성과 통화는 계속 시작되도록 부팅 단계 3개를 다시 연결합니다.",
    "Startup warning": "시작 경고",
    "Skip the warning screen at startup.": "시작 시 경고 화면을 건너뜁니다.",
    "Meters": "Meters",
    "Gauges under Applications: speed, rpm, G-meter, lap timer.":
        "애플리케이션 아래 게이지: 속도, rpm, G미터, 랩 타이머.",
    "Shorter list delay": "목록 지연 단축",
    "Holding the Commander tilted scrolls lists after 0.15 s instead of 1.5 s.":
        "Commander를 기울인 채 유지하면 1.5초가 아닌 0.15초 뒤 목록이 스크롤됩니다.",
    "Camera safety text": "카메라 안전 문구",
    "Blank the safety text over the reversing camera picture.": "후방 카메라 화면 위 안전 문구를 비웁니다.",
    "Parking sensor graphics": "주차 센서 그래픽",
    "Semi-transparent parking sensor graphics (MZD-AIO), so the camera picture shows through.":
        "반투명 주차 센서 그래픽(MZD-AIO)으로 카메라 화면이 비쳐 보입니다.",
    "Hide trimmed items in the menu": "메뉴에서 중단 항목 숨기기",
    "Also hide the sources you stop at boot (DVD/TV, SiriusXM, Pandora, Stitcher, Aha) in the Entertainment menu. Later changes to the boot trim are followed.":
        "부팅 시 중단한 소스(DVD/TV, SiriusXM, Pandora, Stitcher, Aha)를 엔터테인먼트 메뉴에서도 숨깁니다. 이후 부팅 중단 변경도 반영됩니다.",
    "Custom menu": "커스텀 메뉴",
    "Install": "설치", "Remove": "제거", "Update": "업데이트", "Keep": "유지",
    "Leave as-is": "그대로 두기", "Stop at boot": "부팅 시 중단", "Start again": "다시 시작",
    "Skip it": "건너뛰기", "Show it again": "다시 표시", "Shorter": "짧게", "Stock": "순정",
    "Blank it": "비우기", "Hide them": "숨기기", "Show them again": "다시 표시", "Mazda's Home": "Mazda 홈",
    "Choose your tweaks": "트윅 선택",
    "Everything starts as Leave as-is. Choose only what you want to change.":
        "모두 '그대로 두기'에서 시작합니다. 바꾸고 싶은 것만 선택하세요.",
    "Tweaks unlock after you read the check results under Check your car.":
        "차량 확인에서 확인 결과를 읽으면 트윅이 잠금 해제됩니다.",
    "Advanced": "고급",
    "Build without a valid check": "유효한 확인 없이 만들기",
    "Allows Install and Remove for every tweak, for when the car has changed since the check. This "
    "only skips the guidance on this computer: the installer on the car still checks the real "
    "files and changes nothing it does not recognise.":
        "확인 이후 차량이 바뀐 경우를 위해 모든 트윅의 설치와 제거를 허용합니다. 이 컴퓨터의 안내만 건너뜁니다. "
        "차량의 설치 프로그램은 여전히 실제 파일을 확인하고 인식하지 못하는 것은 바꾸지 않습니다.",
    "Car colour:": "차량 색상:",
    "White": "흰색", "Red": "빨간색", "Blue": "파란색", "Grey": "회색", "Silver": "은색",
    "Black": "검은색", "Yellow": "노란색", "Orange": "주황색", "Green": "초록색",
    "Shift sound (a short tone at the shift point):": "시프트 사운드(시프트 지점에서 짧은 소리):",
    "Street": "Street", "Track": "Track", "Cyberpunk": "Cyberpunk", "2077 Night": "2077 Night",
    "Your own Home screen instead of Mazda's: one of your menus or a built-in one. It goes on the car "
    "with Meters, so set Meters to Install as well.":
        "Mazda 홈 대신 내 홈 화면: 만든 메뉴나 내장 메뉴 중 하나. Meters와 함께 차량에 들어가므로 Meters도 "
        "설치로 설정하세요.",
    "Menu": "메뉴",
    "Choose a menu": "메뉴 선택",
    "Touch in Android Auto works while driving only together with Touch while driving, which is not "
    "selected. Without it, touch in Android Auto works when parked.":
        "Android Auto 터치는 '주행 중 터치'와 함께일 때만 주행 중 동작하는데, 선택되지 않았습니다. 없으면 "
        "Android Auto 터치는 주차 중에만 동작합니다.",
    "Hide trimmed items only hides sources you stop at boot. None are stopped yet, so the menu "
    "stays the same until you stop one.":
        "'중단 항목 숨기기'는 부팅 시 중단한 소스만 숨깁니다. 아직 중단한 것이 없어 하나를 중단할 때까지 "
        "메뉴는 그대로입니다.",
    "Custom menu goes on the car with Meters: set Meters to Install (or Update) as well.":
        "커스텀 메뉴는 Meters와 함께 차량에 들어갑니다. Meters도 설치(또는 업데이트)로 설정하세요.",
    "Choose the menu to install under Design your menu > Your menus.":
        "메뉴 디자인 > 내 메뉴에서 설치할 메뉴를 선택하세요.",
    "Your car setup or shift sound changed since the last stick. Set Meters to Install (Update) and press "
    "REPAIR in the car to put it on the car.":
        "지난 스틱 이후 차량 설정이나 시프트 사운드가 바뀌었습니다. Meters를 설치(업데이트)로 설정하고 차량에서 "
        "REPAIR를 눌러 적용하세요.",
    "Your car colour changed since the last stick. Set Parking sensor graphics to Install (Update) to put "
    "the new colour on the car.":
        "지난 스틱 이후 차량 색상이 바뀌었습니다. 새 색상을 적용하려면 주차 센서 그래픽을 설치(업데이트)로 "
        "설정하세요.",
    # blockers (stickflow.blocker)
    "Plug in a USB stick to continue.": "계속하려면 USB 스틱을 꽂으세요.",
    "This USB stick cannot be used yet. See Prepare USB.": "이 USB 스틱은 아직 사용할 수 없습니다. USB 준비를 보세요.",
    "Read the check results to continue.": "계속하려면 확인 결과를 읽으세요.",
    "Choose at least one change to continue.": "계속하려면 변경을 하나 이상 선택하세요.",
    "Read the check results first.": "먼저 확인 결과를 읽으세요.",
    "Choose at least one change under Choose tweaks.": "트윅 선택에서 변경을 하나 이상 선택하세요.",
    "Check your car first, or allow building without a check under Choose tweaks.":
        "먼저 차량을 확인하거나, 트윅 선택에서 확인 없이 만들기를 허용하세요.",
    # step 4
    "This writes the files and your choices to the USB stick. The car itself is not changed yet.":
        "파일과 선택 사항을 USB 스틱에 씁니다. 차량 자체는 아직 바뀌지 않습니다.",
    "What you asked for": "요청한 내용",
    "USB stick": "USB 스틱",
    "What happens in the car": "차량에서 일어나는 일",
    "The car asks you to confirm each change, one at a time.": "차량이 각 변경을 하나씩 확인해 달라고 묻습니다.",
    "It restarts after every change. Leave the stick in: the next one appears when the screen is back.":
        "변경할 때마다 재시작합니다. 스틱을 꽂아 두세요. 화면이 돌아오면 다음 항목이 나타납니다.",
    "When everything is done it shows that your plan is complete.": "모두 끝나면 계획이 완료됐다고 표시합니다.",
    "USB ready": "USB 준비 완료",
    "Eject the stick safely in your computer before you unplug it.":
        "뽑기 전에 컴퓨터에서 스틱을 안전하게 꺼내세요.",
    "In the car: engine on, wait for the home screen, plug the stick into the USB hub.":
        "차량에서: 시동을 걸고 홈 화면을 기다린 뒤 스틱을 USB 허브에 꽂으세요.",
    "Confirm each step on the screen. Nothing has changed on the car until you do.":
        "화면에서 각 단계를 확인하세요. 확인하기 전까지 차량은 바뀌지 않습니다.",
    "Never confirm a Mazda software update screen.": "Mazda 소프트웨어 업데이트 화면은 절대 확인하지 마세요.",
    "For extra certainty: eject the stick, plug it in again and press Verify USB. "
    "This reads the stick itself and changes nothing on it.":
        "더 확실하게 하려면 스틱을 꺼냈다가 다시 꽂고 USB 검증을 누르세요. 스틱 자체를 읽기만 하고 아무것도 "
        "바꾸지 않습니다.",
    "Verify USB": "USB 검증",
    "Nothing chosen yet.": "아직 선택한 것이 없습니다.",
    "Custom": "커스텀",
    "Colour": "색상",
    "No USB stick found.": "USB 스틱이 없습니다.",
    "Choose the USB stick first.": "먼저 USB 스틱을 선택하세요.",
    "Choose at least one tweak to install or remove.": "설치하거나 제거할 트윅을 하나 이상 선택하세요.",
    "Writing and verifying the USB stick…": "USB 스틱 쓰고 검증하는 중…",
    "Comparing the USB stick with this version of MiatOff…": "USB 스틱을 이 MiatOff 버전과 비교하는 중…",
    "Reading the USB stick…": "USB 스틱 읽는 중…",
    "USB ready. Follow the steps on this page.": "USB 준비 완료. 이 페이지의 단계를 따르세요.",
    "USB ready. Eject it safely, then take it to the car.": "USB 준비 완료. 안전하게 꺼내 차량으로 가져가세요.",
    "The USB stick is correct.": "USB 스틱이 올바릅니다.",
    "This USB stick does not match this version of MiatOff.": "이 USB 스틱은 이 MiatOff 버전과 맞지 않습니다.",
    "the read-only check": "읽기 전용 확인",
    "these changes": "이 변경 사항",
    "This stick is complete.": "이 스틱은 완전합니다.",
    "Every file and your plan were read from the stick and match what was prepared.":
        "모든 파일과 계획이 스틱에서 읽혔고 준비한 것과 일치합니다.",
    "This is not the stick that was prepared": "준비한 스틱이 아닙니다",
    "None of the MiatOff files are on it. Plug in the stick you prepared, or prepare this one.":
        "MiatOff 파일이 하나도 없습니다. 준비한 스틱을 꽂거나 이 스틱을 준비하세요.",
    "This stick is not complete": "이 스틱은 완전하지 않습니다",
    "Plug the stick in, choose it under Prepare USB and press Verify USB again.":
        "스틱을 꽂고 USB 준비에서 선택한 뒤 USB 검증을 다시 누르세요.",
    # designer pages
    "Make your own gauge pages in your web browser, then choose which ones go on the stick.":
        "웹 브라우저에서 게이지 페이지를 만들고, 스틱에 넣을 것을 선택하세요.",
    "Open the designer": "디자이너 열기",
    "The designer opens in your web browser on this computer and saves your work in that browser, so always open it from here. Keep this window open while you design: closing MiatOff stops the designer. In the designer, Send to MiatOff adds your pages below.":
        "디자이너는 이 컴퓨터의 웹 브라우저에서 열리고 작업은 그 브라우저에 저장되므로 항상 여기서 여세요. "
        "디자인하는 동안 이 창을 열어 두세요. MiatOff를 닫으면 디자이너가 멈춥니다. 디자이너에서 MiatOff로 "
        "보내기를 하면 페이지가 아래에 추가됩니다.",
    "Open designer": "디자이너 열기",
    "Copy address": "주소 복사",
    "Not started.": "시작 안 함.",
    "Your pages": "내 페이지",
    "Choose the pages that go on the stick, up to eight. Send to MiatOff in the designer brings every "
    "Custom page here; sending again updates them and keeps your choices.":
        "스틱에 넣을 페이지를 최대 8개까지 선택하세요. 디자이너에서 MiatOff로 보내기를 하면 모든 커스텀 "
        "페이지가 여기로 오고, 다시 보내면 업데이트되며 선택은 유지됩니다.",
    "No pages sent yet. Open the designer to get started.": "아직 보낸 페이지가 없습니다. 디자이너를 열어 시작하세요.",
    "Select all": "모두 선택", "Select none": "선택 해제", "Refresh list": "목록 새로고침",
    "Export selected meters…": "선택한 Meters 내보내기…",
    "To put the chosen pages on the stick, set Meters to Install under Choose tweaks (it shows "
    "Update once a check finds Meters on the car).":
        "선택한 페이지를 스틱에 넣으려면 트윅 선택에서 Meters를 설치로 설정하세요(확인에서 차량의 Meters를 "
        "찾으면 업데이트로 표시됩니다).",
    "Go to Choose tweaks": "트윅 선택으로 이동",
    "Removed pages": "제거된 페이지",
    "When Send to MiatOff is used from a designer draft that lacks some pages, the designer asks first "
    "and then moves those pages here. Restore puts a page back in the list above, not selected. A "
    "restored page that is not in the editor draft will be offered for removal again on the next Send.":
        "일부 페이지가 없는 디자이너 초안에서 MiatOff로 보내기를 사용하면, 디자이너가 먼저 묻고 그 페이지를 "
        "여기로 옮깁니다. 복원하면 페이지가 위 목록으로 돌아가지만 선택되지는 않습니다. 편집기 초안에 없는 "
        "복원 페이지는 다음 보내기에서 다시 제거 제안됩니다.",
    "No removed pages.": "제거된 페이지가 없습니다.",
    "Good to know": "알아 두기",
    "In the car the chosen pages are under Applications > Meters > CUSTOM, with live data. To change "
    "them, make a new stick with Meters set to Install (Update) and press REPAIR in the car. Export "
    "selected meters saves a backup file the car does not read; for a complete backup use Export > "
    "Back up entire project in the designer.":
        "차량에서 선택한 페이지는 애플리케이션 > Meters > CUSTOM 아래에 실시간 데이터와 함께 있습니다. 바꾸려면 "
        "Meters를 설치(업데이트)로 설정한 새 스틱을 만들고 차량에서 REPAIR를 누르세요. 선택한 Meters 내보내기는 "
        "차량이 읽지 않는 백업 파일을 저장합니다. 전체 백업은 디자이너의 내보내기 > 전체 프로젝트 백업을 사용하세요.",
    "Try new pages parked first.": "새 페이지는 먼저 주차 상태에서 시험하세요.",
    "Make your own Mazda Home screen in your web browser, then choose which one goes on the stick.":
        "웹 브라우저에서 Mazda 홈 화면을 만들고, 스틱에 넣을 것을 선택하세요.",
    "The designer opens in your web browser on this computer and saves your work in that browser, so always open it from here. Keep this window open while you design: closing MiatOff stops the designer. In the designer, Send to MiatOff adds your menu below.":
        "디자이너는 이 컴퓨터의 웹 브라우저에서 열리고 작업은 그 브라우저에 저장되므로 항상 여기서 여세요. "
        "디자인하는 동안 이 창을 열어 두세요. MiatOff를 닫으면 디자이너가 멈춥니다. 디자이너에서 MiatOff로 "
        "보내기를 하면 메뉴가 아래에 추가됩니다.",
    "Your menus": "내 메뉴",
    "Choose the menu that goes on the stick. The built-in menus are ready to use. Send to MiatOff in "
    "the designer brings your menu here; sending one with the same name updates it.":
        "스틱에 넣을 메뉴를 선택하세요. 내장 메뉴는 바로 사용할 수 있습니다. 디자이너에서 MiatOff로 보내기를 "
        "하면 메뉴가 여기로 오고, 같은 이름으로 보내면 업데이트됩니다.",
    "To put the chosen menu on the stick, set Custom menu and Meters to Install under Choose tweaks "
    "(Meters shows Update once a check finds it on the car).":
        "선택한 메뉴를 스틱에 넣으려면 트윅 선택에서 커스텀 메뉴와 Meters를 설치로 설정하세요(확인에서 "
        "차량에서 찾으면 Meters가 업데이트로 표시됩니다).",
    "In the car the chosen menu replaces Mazda's Home screen and the order the Commander knob goes "
    "through it. Applications, Entertainment, Communication, Navigation and Settings use Mazda's own "
    "routes; FM, DAB, Bluetooth, Android Auto, CarPlay and Meters open their list for a moment and then "
    "that item, as a tap would. If anything is not as expected, Mazda's own Home stays. To change the "
    "menu, make a new stick with Custom menu and Meters set to Install and press REPAIR in the car; "
    "Custom menu > Mazda's Home brings back Mazda's own.":
        "차량에서 선택한 메뉴는 Mazda 홈 화면과 Commander 노브가 이동하는 순서를 바꿉니다. 애플리케이션, "
        "엔터테인먼트, 커뮤니케이션, 내비게이션, 설정은 Mazda 자체 경로를 사용하고, FM, DAB, Bluetooth, "
        "Android Auto, CarPlay, Meters는 목록을 잠깐 연 뒤 탭한 것처럼 그 항목을 엽니다. 예상과 다르면 Mazda "
        "자체 홈이 유지됩니다. 메뉴를 바꾸려면 커스텀 메뉴와 Meters를 설치로 설정한 새 스틱을 만들고 차량에서 "
        "REPAIR를 누르세요. 커스텀 메뉴 > Mazda 홈으로 Mazda 자체 홈으로 돌아갑니다.",
    "Try a new menu parked first.": "새 메뉴는 먼저 주차 상태에서 시험하세요.",
    "no change to Home": "홈 변경 없음",
    "built in": "내장", " (built in)": " (내장)",
    "sent from the designer": "디자이너에서 보냄",
    "Preview": "미리보기",
    "No menu chosen yet.": "아직 선택한 메뉴가 없습니다.",
    "Your choice is saved on this computer.": "선택 사항이 이 컴퓨터에 저장됩니다.",
    "Home menu": "홈 메뉴",
    "Meters Designer": "Meters 디자이너",
    "Custom meters export": "커스텀 Meters 내보내기",
    "Export selected custom meters": "선택한 커스텀 Meters 내보내기",
    "Meters selection": "Meters 선택",
    "Select at least one Custom page first.": "먼저 커스텀 페이지를 하나 이상 선택하세요.",
    "Restore": "복원",
    "Could not start.": "시작할 수 없습니다.",
    # stick doctor (tools/stickdoctor.py plain words)
    "Nothing to read on this stick": "이 스틱에서 읽을 것이 없습니다",
    "The last run finished": "마지막 실행이 완료됐습니다",
    "The last run did not finish": "마지막 실행이 완료되지 않았습니다",
    "The change finished, but the unit did not restart": "변경은 끝났지만 유닛이 재시작하지 않았습니다",
    "The last run was cancelled": "마지막 실행이 취소됐습니다",
    "You cancelled in the car, so nothing was changed.": "차량에서 취소해서 아무것도 바뀌지 않았습니다.",
    "Your plan was already complete": "계획이 이미 완료돼 있었습니다",
    "Everything in the plan was already done, so nothing was changed.":
        "계획의 모든 것이 이미 완료돼 있어 아무것도 바뀌지 않았습니다.",
    "Your plan could not be finished": "계획을 완료할 수 없었습니다",
    "The plan has a step that cannot run on this unit, so nothing was changed.":
        "계획에 이 유닛에서 실행할 수 없는 단계가 있어 아무것도 바뀌지 않았습니다.",
    "Choose that tweak as Leave as-is, or make the stick again after checking the unit.":
        "그 트윅을 '그대로 두기'로 선택하거나, 유닛을 확인한 뒤 스틱을 다시 만드세요.",
    "The run was interrupted": "실행이 중단됐습니다",
    "The last run stopped before it ended": "마지막 실행이 끝나기 전에 멈췄습니다",
    "The unit runs another firmware than this kit was made for, so it refused to change anything.":
        "유닛이 이 키트용이 아닌 다른 펌웨어를 실행 중이라 변경을 거부했습니다.",
    "The installer could not read the unit's firmware version, so it changed nothing.":
        "설치 프로그램이 유닛 펌웨어 버전을 읽을 수 없어 아무것도 바꾸지 않았습니다.",
    "A system file of the unit is not the one this kit was checked against, so it changed nothing.":
        "유닛 시스템 파일이 이 키트가 확인한 파일이 아니라 아무것도 바꾸지 않았습니다.",
    "The unit's Service Manager uses a configuration this kit does not know, so it changed nothing.":
        "유닛의 Service Manager가 이 키트가 모르는 설정을 사용해 아무것도 바꾸지 않았습니다.",
    "The unit's data area was not writable as expected, so it changed nothing.":
        "유닛 데이터 영역이 예상대로 쓰기 가능하지 않아 아무것도 바꾸지 않았습니다.",
    "A file on the stick is missing or damaged. Make the install stick again.":
        "스틱 파일이 없거나 손상됐습니다. 설치 스틱을 다시 만드세요.",
    "TouchTune is not on this stick. Make the install stick again.":
        "이 스틱에 TouchTune이 없습니다. 설치 스틱을 다시 만드세요.",
    "The unit's Android Auto files are not a version this kit knows, so it changed nothing.":
        "유닛의 Android Auto 파일이 이 키트가 아는 버전이 아니라 아무것도 바꾸지 않았습니다.",
    "A file on the unit is not a version this kit knows, or its stock backup is missing, so it left it alone.":
        "유닛 파일이 이 키트가 아는 버전이 아니거나 순정 백업이 없어 그대로 두었습니다.",
    "A file could not be prepared the way the kit expected, so it left the unit alone.":
        "파일을 키트가 예상한 방식으로 준비할 수 없어 유닛을 그대로 두었습니다.",
    "A file was checked after it was written and did not match. The kit stopped and rolled back.":
        "파일을 쓴 뒤 확인했는데 일치하지 않았습니다. 키트가 멈추고 되돌렸습니다.",
    "Undoing a change did not fully finish. Run this stick again and choose the remove step.":
        "변경 되돌리기가 완전히 끝나지 않았습니다. 이 스틱을 다시 실행하고 제거 단계를 선택하세요.",
    "The chosen step does not fit the unit's current state, so it was refused.":
        "선택한 단계가 유닛 현재 상태와 맞지 않아 거부됐습니다.",
    "The unit did not accept the restart request. The changes are finished; switch the unit off and on.":
        "유닛이 재시작 요청을 받아들이지 않았습니다. 변경은 끝났으니 유닛을 껐다 켜세요.",
    "The unit's pop-up did not show, so nothing was done.": "유닛 팝업이 나타나지 않아 아무것도 하지 않았습니다.",
    "The unit's storage could not be written safely, so the run stopped.":
        "유닛 저장소에 안전하게 쓸 수 없어 실행이 멈췄습니다.",
    "Another run was already going, so this one stopped.": "다른 실행이 이미 진행 중이라 이 실행이 멈췄습니다.",
    "After the change the unit was not in the expected state, so the run stopped.":
        "변경 후 유닛이 예상 상태가 아니라 실행이 멈췄습니다.",
    "A tool the installer needs is missing or did not answer on this unit, so the run stopped.":
        "설치 프로그램에 필요한 도구가 없거나 이 유닛에서 응답하지 않아 실행이 멈췄습니다.",
    "Something on the unit was not as expected, so the kit left it alone.":
        "유닛의 무언가가 예상과 달라 키트가 그대로 두었습니다.",
    "Android Auto touch is not installed (stock).": "Android Auto 터치가 설치되지 않았습니다(순정).",
    "Touch in Android Auto is installed.": "Android Auto 터치가 설치됐습니다.",
    "Touch in Android Auto is installed but switched off.": "Android Auto 터치가 설치됐지만 꺼져 있습니다.",
    "Touch in Android Auto is only partly installed. Run the stick again.":
        "Android Auto 터치가 부분적으로만 설치됐습니다. 스틱을 다시 실행하세요.",
    "The unit's Android Auto files are not a version this kit knows.":
        "유닛의 Android Auto 파일이 이 키트가 아는 버전이 아닙니다.",
    "The installer stopped with a message that has no plain-words explanation yet.":
        "설치 프로그램이 아직 쉬운 설명이 없는 메시지와 함께 멈췄습니다.",
    "Put the stick in the car's USB port and follow the prompts, then plug it in here again.":
        "스틱을 차량 USB 포트에 꽂고 안내를 따른 뒤, 여기에 다시 꽂으세요.",
    "Remove the stick when the unit has restarted, or leave it in if your plan has another step.":
        "유닛이 재시작하면 스틱을 제거하거나, 계획에 다른 단계가 있으면 꽂아 두세요.",
    "Run this stick again and choose the remove step to finish the undo.":
        "이 스틱을 다시 실행하고 제거 단계를 선택해 되돌리기를 마치세요.",
    "The installer reported a failure without an error line.": "설치 프로그램이 오류 줄 없이 실패를 보고했습니다.",
    "Nothing is left half-done on purpose: every step is checked and the unit still starts. "
    "If the unit runs normally, you can try the stick again.":
        "의도적으로 반쯤 된 상태로 남기지 않습니다. 모든 단계를 확인하고 유닛은 여전히 시작합니다. 유닛이 "
        "정상 동작하면 스틱을 다시 시도할 수 있습니다.",
    "If it fails again, send the two files below (log and state) when you ask for help.":
        "다시 실패하면 도움을 요청할 때 아래 두 파일(로그와 상태)을 보내세요.",
    "Switch the car off and on again, then remove the stick.": "차량을 껐다 켠 뒤 스틱을 제거하세요.",
    "Your plan has one more step. Leave the stick in the car while it restarts and the next step runs.":
        "계획에 단계가 하나 더 있습니다. 재시작하는 동안 스틱을 차량에 꽂아 두면 다음 단계가 실행됩니다.",
    "Remove the stick when the unit has restarted.": "유닛이 재시작하면 스틱을 제거하세요.",
    "The stick was taken out before the installer could do its work, so nothing was changed.":
        "설치 프로그램이 작업하기 전에 스틱이 제거돼 아무것도 바뀌지 않았습니다.",
    "Another run was already active, so this one stopped without changing anything.":
        "다른 실행이 이미 활성화돼 있어 이 실행은 아무것도 바꾸지 않고 멈췄습니다.",
    "Run the stick again and leave it in until the unit restarts.":
        "스틱을 다시 실행하고 유닛이 재시작할 때까지 꽂아 두세요.",
    # drive problems (tools/stickkit.py DriveInfo.problems)
    "it is not a USB drive": "USB 드라이브가 아닙니다",
    "it uses a GPT partition table and the car needs MBR": "GPT 파티션 테이블을 쓰는데 차량은 MBR이 필요합니다",
    "it has no partition table and the car needs MBR with one partition":
        "파티션 테이블이 없는데 차량은 파티션 1개의 MBR이 필요합니다",
    "its partition table could not be read": "파티션 테이블을 읽을 수 없습니다",
    "the volume is not the first partition on the stick": "볼륨이 스틱의 첫 번째 파티션이 아닙니다",
    "an unknown format": "알 수 없는 포맷",
}

# Dynamic strings (f-strings assembled in the GUI / stickflow / stickdoctor).
PATTERNS = [
    (re.compile(r"^MBR, partition (\d+)$"), r"MBR, 파티션 \1"),
    (re.compile(r"^Not usable: (.+)\.$"), r"사용 불가: \1."),
    (re.compile(r"^That did not work: (.+)$", re.S), r"실패했습니다: \1"),
    (re.compile(r"^Saved (.+) next to the check results on the stick\.$"),
     r"확인 결과 옆 스틱에 \1을(를) 저장했습니다."),
    (re.compile(r"^No check results found on (.+)\.\nMake the check stick, run it in the car, "
                r"then read the results again\.$", re.S),
     r"\1에서 확인 결과를 찾을 수 없습니다.\n확인용 스틱을 만들어 차량에서 실행한 뒤 결과를 다시 읽으세요."),
    (re.compile(r"^The car colour could not be saved: (.+)$", re.S), r"차량 색상을 저장할 수 없습니다: \1"),
    (re.compile(r"^The shift sound choice could not be saved: (.+)$", re.S),
     r"시프트 사운드 선택을 저장할 수 없습니다: \1"),
    (re.compile(r"^(\d+) Meters page\(s\) you designed$"), r"디자인한 Meters 페이지 \1개"),
    (re.compile(r"^Parking sensor car outline: (.+)$"), r"주차 센서 차량 윤곽: \1"),
    (re.compile(r"^\nThe MiatOff (.+) files on it will be replaced\. Check results and logs stay\.$"),
     r"\n스틱의 MiatOff \1 파일이 교체됩니다. 확인 결과와 로그는 남습니다."),
    (re.compile(r"^Chosen: (.+)\.$"), r"선택됨: \1."),
    (re.compile(r"^Home menus could not be read; nothing was changed\. (.+)$", re.S),
     r"홈 메뉴를 읽을 수 없습니다. 아무것도 바뀌지 않았습니다. \1"),
    (re.compile(r"^Remove \"(.+)\" from your menus\? The designer keeps its own draft\.$"),
     r"메뉴에서 \"\1\"을(를) 제거할까요? 디자이너는 자체 초안을 유지합니다."),
    (re.compile(r"^(.+) \(built in\)$"), r"\1 (내장)"),
    (re.compile(r"^(\d+) items · (.+)$"), r"항목 \1개 · \2"),
    (re.compile(r"^Custom menu: (.+)$"), r"커스텀 메뉴: \1"),
    (re.compile(r"^no menu chosen$"), r"선택한 메뉴 없음"),
    (re.compile(r"^your menu$"), r"내 메뉴"),
    (re.compile(r"^(.+): Mazda's own Home again$"), r"\1: 다시 Mazda 자체 홈"),
    (re.compile(r"^(.+) \(on the last stick\)$"), r"\1 (지난 스틱에 있음)"),
    (re.compile(r"^Car: default ND1 1\.5 · set your car in the designer \(Project → Car setup\)$"),
     r"차량: 기본 ND1 1.5 · 디자이너에서 차량 설정(Project → Car setup)"),
    (re.compile(r"^Car: (.+) · red from (\d+) rpm$"), r"차량: \1 · \2 rpm부터 레드존"),
    (re.compile(r"^Car: (.+)$"), r"차량: \1"),
    (re.compile(r"^Shift sound: (.+) \(custom pages: set per page in the designer\)$"),
     r"시프트 사운드: \1 (커스텀 페이지: 디자이너에서 페이지별 설정)"),
    (re.compile(r"^off$"), r"꺼짐"),
    (re.compile(r"^Parking sensor car colour: (.+)$"), r"주차 센서 차량 색상: \1"),
    (re.compile(r"^(.+) \(default\)$"), r"\1 (기본값)"),
    (re.compile(r"^Running at (.+)$"), r"\1에서 실행 중"),
    (re.compile(r"^Using the designer already running at (.+)$"), r"이미 \1에서 실행 중인 디자이너 사용 중"),
    (re.compile(r"^Port (\d+) is in use by another program or by a designer started from a different MiatOff window or "
                r"folder\. Close the old designer / MiatOff window, then reopen the designer "
                r"from this window, so the editor and builder use the same custom meters library\.$", re.S),
     r"포트 \1을(를) 다른 프로그램이나 다른 MiatOff 창/폴더에서 시작한 디자이너가 사용 중입니다. 이전 디자이너/"
     r"MiatOff 창을 닫고 이 창에서 디자이너를 다시 열어 편집기와 빌더가 같은 커스텀 Meters 라이브러리를 쓰게 하세요."),
    (re.compile(r"^(\d+) older saved theme\(s\) could not be converted and were skipped; "
                r"they are untouched in the library file\.$"),
     r"이전에 저장한 테마 \1개를 변환할 수 없어 건너뛰었습니다. 라이브러리 파일에는 그대로 있습니다."),
    (re.compile(r"^(.+)\n(\d+) instruments$"), r"\1\n인스트루먼트 \2개"),
    (re.compile(r"^(\d+) of (\d+) pages chosen\. Your choice is saved on this computer\.$"),
     r"페이지 \2개 중 \1개 선택됨. 선택 사항이 이 컴퓨터에 저장됩니다."),
    (re.compile(r"^Library could not be read; existing data was preserved\. (.+)$", re.S),
     r"라이브러리를 읽을 수 없습니다. 기존 데이터는 보존됐습니다. \1"),
    (re.compile(r"^(.+)\n(\d+) instruments, removed (.+) UTC$"), r"\1\n인스트루먼트 \2개, \3 UTC에 제거됨"),
    (re.compile(r"^Removed pages could not be read; nothing was changed\. (.+)$", re.S),
     r"제거된 페이지를 읽을 수 없습니다. 아무것도 바뀌지 않았습니다. \1"),
    (re.compile(r"^Restored (.+)\. It is in the list above, not selected\.$"),
     r"\1을(를) 복원했습니다. 위 목록에 있으며 선택되지 않았습니다."),
    (re.compile(r"^Not restored: (.+)$", re.S), r"복원 안 됨: \1"),
    (re.compile(r"^Exported (\d+) selected pages as a backup file\. The car does not read it\.$"),
     r"선택한 페이지 \1개를 백업 파일로 내보냈습니다. 차량은 읽지 않습니다."),
    (re.compile(r"^Custom pages: (\d+) \(shown under Applications > Meters > CUSTOM\)$"),
     r"커스텀 페이지: \1개 (애플리케이션 > Meters > CUSTOM 아래 표시)"),
    (re.compile(r"^Custom pages: (\d+) included, so a Meters already on the car "
                r"is not reported as outdated$"),
     r"커스텀 페이지: \1개 포함되어, 차량에 이미 있는 Meters가 오래된 것으로 보고되지 않습니다"),
    (re.compile(r"^\n\nThis USB stick holds the MiatOff (.+) files\. They will be replaced; "
                r"check results and logs on the stick stay\.$"),
     r"\n\n이 USB 스틱에는 MiatOff \1 파일이 있습니다. 교체되며, 스틱의 확인 결과와 로그는 남습니다."),
    (re.compile(r"^Write (.+) to the USB stick (.+)\?(.*)$", re.S), r"\1을(를) USB 스틱 \2에 쓸까요?\3"),
    (re.compile(r"^USB ready, but the menu on it could not be remembered: (.+)$", re.S),
     r"USB 준비 완료, 하지만 메뉴를 기억할 수 없습니다: \1"),
    (re.compile(r"^USB ready, but the car setup on it could not be remembered: (.+)$", re.S),
     r"USB 준비 완료, 하지만 차량 설정을 기억할 수 없습니다: \1"),
    (re.compile(r"^USB ready, but the car colour on it could not be remembered: (.+)$", re.S),
     r"USB 준비 완료, 하지만 차량 색상을 기억할 수 없습니다: \1"),
    (re.compile(r"^\.\.\. and (\d+) more$"), r"... 외 \1개 더"),
    (re.compile(r"^(\d+) files? differ or are missing: (.+)\. Prepare the stick again, or use another stick\.$"),
     r"파일 \1개가 다르거나 없습니다: \2. 스틱을 다시 준비하거나 다른 스틱을 사용하세요."),
    (re.compile(r"^Custom pages could not be read \((.+)\); this stick has none\.$", re.S),
     r"커스텀 페이지를 읽을 수 없습니다(\1). 이 스틱에는 없습니다."),
    # stick doctor dynamic lines
    (re.compile(r"^This stick has no MiatOff log or state report\. It has not been used in the car yet, or it is not the .*$", re.S),
     r"이 스틱에는 MiatOff 로그나 상태 보고서가 없습니다. 아직 차량에서 사용하지 않았거나 MiatOff 스틱이 아닙니다."),
    (re.compile(r"^The unit reports firmware (.+); this kit is made for (.+)\.$"),
     r"유닛 펌웨어는 \1이고, 이 키트는 \2용입니다."),
    (re.compile(r"^it is formatted as (.+) and the car needs FAT32$"),
     r"\1(으)로 포맷됐는데 차량은 FAT32가 필요합니다"),
    (re.compile(r"^This USB stick has a file named (.+)\. In the car it undoes the Meters and startup-warning "
                r"changes without asking, so MiatOff will not write to this stick\. If you no longer need that, delete the "
                r"file yourself, or use another stick\.$", re.S),
     r"이 USB 스틱에 \1 파일이 있습니다. 차량에서는 묻지 않고 Meters와 시작 경고 변경을 되돌리므로 MiatOff가 "
     r"이 스틱에 쓰지 않습니다. 더 이상 필요 없으면 파일을 직접 삭제하거나 다른 스틱을 사용하세요."),
    (re.compile(r"^This USB stick holds files that are not from MiatOff: (.+)\. Nothing was changed\. Use another stick, or "
                r"move those files off this one first\.$", re.S),
     r"이 USB 스틱에 MiatOff 파일이 아닌 파일이 있습니다: \1. 아무것도 바뀌지 않았습니다. 다른 스틱을 쓰거나 "
     r"그 파일을 먼저 옮기세요."),
    (re.compile(r"^The log holds (\d+) runs; this is about the last one \(installer (.+)\)\.$"),
     r"로그에 실행 기록이 \1개 있습니다. 이는 마지막 실행(설치 프로그램 \2)에 대한 것입니다."),
]
