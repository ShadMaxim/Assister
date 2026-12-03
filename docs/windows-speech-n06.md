# Проверка речи Windows — N06

Проверка исследования: 03.12.2026. Целевая Windows-система и Windows-сборка приложения в текущем окружении отсутствуют: рабочая машина — macOS ARM; инструменты MinGW, Wine и PowerShell, а также Parallels и VMware не обнаружены. Поэтому доступность движка, захват микрофона, разрешения, ru-RU, текстовый fallback и работу в выбранном формате пакета здесь проверить нельзя. N06 остаётся открытой до проверки на Windows.

## Что подтверждено

- Системный `Windows.Media.SpeechRecognition` требует package identity для запуска recognizer. Microsoft также указывает на объявление microphone capability в манифесте пакета. Следовательно, этот путь зависит от решения о формате установки из N07.
- В документации Microsoft описаны выбор языка распознавателя и проверка доступности языка. Это не подтверждает наличие или качество `ru-RU` на конкретной тестовой Windows-системе.
- Upstream `whisper.cpp` документирует сборку для Windows и пример потокового распознавания с микрофона через SDL2. Это подтверждает наличие поддерживаемого направления разработки, но не готового адаптера Assister, готового бинарного пакета, разрешений приложения или качество речи на Windows.
- Имеющийся T13 сравнивает whisper.cpp и Apple Speech на восьми WAV на macOS. У Whisper WER 39,1%, у Apple Speech 17,2%; эти данные не измеряют живой микрофон и не представляют Windows. Модель `ggml-base.bin` занимает 141,1 МиБ и пока не поставляется с приложением.

## Вывод и оставшаяся проверка

Пока нельзя выбрать Windows-движок по результатам реальной приёмки. Практически следует включить Whisper в сравнение для Windows: это избегает требования package identity системного API, но добавляет поставку нативной библиотеки и модели. Окончательный выбор зависит от N07 и Windows-прогона.

Для закрытия N06 на Windows нужно собрать приложение в выбранном формате и проверить на чистом профиле:

1. Запуск выбранного движка и доступность ru-RU.
2. Запрос и отказ в разрешении микрофона, повторное включение разрешения и понятный текстовый fallback.
3. Эталонные фразы из голосового корпуса на живом микрофоне в тишине и бытовом шуме; записать распознанный текст и WER.
4. Для Whisper — комплектность и размер модели, запуск без сети, фактическое потребление памяти и задержка с микрофона. Для системного API — package identity, microphone capability и результат после установки именно выбранного пакета.

## Источники

- [Microsoft: распознавание речи в приложениях Windows](https://learn.microsoft.com/en-us/windows/apps/develop/input/speech-recognition)
- [Microsoft: объявления возможностей приложения](https://learn.microsoft.com/en-us/windows/apps/package-and-deploy/app-capability-declarations)
- [Microsoft: выбор языка распознавателя](https://learn.microsoft.com/en-us/windows/apps/develop/input/specify-the-speech-recognizer-language)
- [whisper.cpp: upstream README](https://github.com/ggml-org/whisper.cpp)
- [whisper.cpp: пример потокового распознавания](https://github.com/ggml-org/whisper.cpp/blob/master/examples/stream/README.md)
- [whisper.cpp: Windows CI-сборка](https://github.com/ggml-org/whisper.cpp/blob/master/.github/workflows/build-windows.yml)
- [Предыдущая проверка T13 на macOS](whisper-spike/README.md)
