<div align="center">

# FrameHUD

Debug-панель поверх работающего Android-приложения.<br>
Раскладывает каждый кадр по стадиям и показывает, какая из них тормозит.

[![Maven Central](https://img.shields.io/maven-central/v/com.timkrest/framehud)](https://central.sonatype.com/artifact/com.timkrest/framehud)
[![Build](https://github.com/timkrest/FrameHUD/actions/workflows/build.yml/badge.svg)](https://github.com/timkrest/FrameHUD/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue)](LICENSE)
[![API 24+](https://img.shields.io/badge/API-24%2B-brightgreen)](https://developer.android.com/tools/releases/platforms)

[English](README.md) · [Русский](README.ru.md)

<img src="docs/panel-demo.gif" alt="Панель поверх примера: список скроллится, включаются две нагрузки, и вердикт меняется на delay" width="320">

</div>

На записи скроллится список, потом включаются две тяжелые нагрузки. Вердикт под графиком меняется на
`delay`: главный поток был еще занят, когда пришло время кадра. Строки render thread и GPU погашены,
потому что запись сделана на эмуляторе, а там эту работу выполняет компьютер.

## Быстрый старт

```kotlin
dependencies {
    debugImplementation("com.timkrest:framehud:0.23.0")
}
```

Запустите приложение. Панель появится сама и будет следовать за activity, у которой фокус.

С `debugImplementation` FrameHUD не попадает в релизную сборку. Если вы вызываете `FrameHud` вне
`src/debug` или подключаете `framehud-compose`, который вызывает его за вас, релизу этот класс все
равно нужен, чтобы собраться и работать. В `framehud-noop` тот же API с пустыми телами:

```kotlin
releaseImplementation("com.timkrest:framehud-noop:0.23.0")
```

## Возможности

Пока приложение работает:

- Время каждой стадии: `input`, `anim`, `layout` и `draw` на main thread, `sync`, `command` и `swap`
  на render thread, затем `gpu`.
- Вероятная причина потерянных кадров: троттлинг, паузы GC, редкие тики Choreographer или поздний
  старт.
- Статистика по экранам. Имя экрана FrameHUD берет у activity, фрагмента или destination в
  Navigation.
- Панель рисуется в своем окне, поэтому ее кадры не попадают в ваши цифры.

После прогона:

- Каждый всплеск jank и замороженный кадр, вместе с кадрами вокруг него и показаниями на тот момент.
  Если главный поток стоял, сохраняется и его стек.
- Чем кончился прошлый запуск: ANR, краш или память, которую забрала система, и на каком экране. Для
  ANR видно и то, где стоял главный поток.
- Отчеты о сессии в JSON и HTML, команды adb для QA, секции и счетчики в системном трейсе.

JankStats дает колбэк на каждый кадр, остальное пишете вы. В [сравнении](docs/comparison.ru.md) есть
еще Macrobenchmark, Perfetto и Play Vitals.

## Как читать панель

В шапке частота тиков главного потока, бюджет кадра и FPS. Вердикт под графиком называет стадию, с
которой стоит начать, а `◀` помечает ее строку. В колонках текущий кадр, среднее по окну и пик с
последнего сброса.

| Жест | Что делает |
| --- | --- |
| Перетаскивание | Двигает панель |
| Тап | Переключает все строки, строки кадра и одну строку |
| Долгое нажатие | Замораживает показания, сбор продолжается |
| `▤` | Открывает [худшие экраны](docs/guide.ru.md#история-экранов) |
| `×` | Сбрасывает окно, сессию и пики |

[Как читать панель](docs/metrics.ru.md) объясняет каждую строку и что делать, когда она краснеет.

## Падение тестов из-за jank

```kotlin
androidTestImplementation("com.timkrest:framehud-instrumentation:0.23.0")
```

```kotlin
@get:Rule val noJank = DetectJankAfterTestSuccess(JankThresholds(maxJankPercent = 2f))
```

Тест можно сравнивать и с
[прошлыми прогонами на том же устройстве](docs/guide.ru.md#падение-тестов-из-за-jank).

## Модули

| Артефакт | Что это | Как подключать |
| --- | --- | --- |
| `framehud` | Панель вместе со сбором и командами adb | `debugImplementation` |
| `framehud-metrics` | Сбор, события и экспорт, без окна и без разрешений | QA-флейвор, например `qaImplementation` |
| `framehud-qa` | Команды adb для сборки на `framehud-metrics` | рядом с `framehud-metrics` |
| `framehud-compose` | `MarkWhileScrolling` и `CountCompositions` | `implementation`, а в релизе `framehud-noop` |
| `framehud-instrumentation` | Правило для тестов на jank и `FrameHudResetRule` | `androidTestImplementation` |
| `framehud-noop` | Тот же API с пустыми телами | `releaseImplementation` |

## Требования

| | Минимум |
| --- | --- |
| `minSdk` | 24 |
| `compileSdk` | 34; `framehud-noop` не требует никакого |
| Kotlin | 2.1 |
| Android Gradle Plugin | 8.6 |
| Compose, только для `framehud-compose` | 1.7.8 |

Тайминги GPU требуют API 31+ и драйвера, который их сообщает.

<details>
<summary>Какие библиотеки FrameHUD может поднять в приложении</summary>

Библиотека указанной версии или новее остается как есть. Более старая поднимется.

| Библиотека | Версия | Где |
| --- | --- | --- |
| `kotlin-stdlib` | 2.2.0 | в любой сборке |
| `kotlinx-coroutines` | 1.6.4 | в любой сборке |
| `androidx.annotation` | 1.2.0 | в любой сборке |
| `androidx.activity` | 1.7.0 | в сборке с `framehud` или `framehud-metrics` |
| `androidx.core` | 1.12.0 | в сборке с `framehud` или `framehud-metrics` |
| `androidx.tracing` | 1.0.0 | в сборке с `framehud` или `framehud-metrics` |

Последние три приносят свои зависимости, например `androidx.lifecycle` 2.6.1.

</details>

## Пример

```
./gradlew :sample:installDebug
```

В примере семь нагрузок, среди них overdraw, вложенная верстка и мусор для GC, и каждая двигает свою
метрику. На других вкладках показания без панели и то, чем заканчивается прогон QA: базлайн, прошлые
прогоны, инциденты и экспорт.

## Документация

| Страница | Что внутри |
| --- | --- |
| [Руководство](docs/guide.ru.md) | Настройка, события и инциденты, экраны и метки, экспорт, adb, базлайны, разбор проблем |
| [Как читать панель](docs/metrics.ru.md) | Каждая строка, как замерять экран, что делать, когда что-то красное |
| [Сравнение инструментов](docs/comparison.ru.md) | FrameHUD рядом с JankStats, Macrobenchmark, Perfetto и Play Vitals |
| [Как понять, какая стадия кадра тормозит приложение](docs/article-frame-phases.ru.md) | Статья о двух багах рендеринга, которые счетчик кадров показывает одинаково |
| [Справочник API](https://javadoc.io/doc/com.timkrest/framehud-metrics) | Генерируется из исходников каждого релиза |
| [Список изменений](CHANGELOG.md) | Что поменялось в каждом релизе |

Как собрать проект и что проверить перед pull request, написано в [CONTRIBUTING.md](CONTRIBUTING.md).
Бот попросит подписать [CLA](CLA.md).

## Лицензия

Apache 2.0. См. [LICENSE](LICENSE) и [NOTICE](NOTICE).
