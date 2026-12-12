# VHdiagram
Calculation of flight speeds and altitudes, export of results to Excel.

## Ограничения скоростей по умолчанию

| Ряд | Ограничение |
| --- | --- |
| Vd | Число Маха ограничено значением `Md max`. |
| Vc | Число Маха ограничено значением `Mc max`. |
| Va | Точка исключается, если число Маха Va превышает рассчитанное число Маха Vc на той же высоте. |
| Vs | Верхнего ограничения по числу Маха нет. |

## Переносимая версия для Windows

В IntelliJ IDEA укажите JDK 26 в **Settings → Build, Execution, Deployment → Build Tools → Maven → Runner → JRE**. Выберите конфигурацию **Build Portable Windows** в меню **Run** и запустите её. Из терминала эту же сборку запускает команда `mvn -Pportable-windows verify`.

Первая сборка создаёт `target/portable/VHdiagram/VHdiagram.exe`. Если эта папка уже есть, новая версия сохраняется в отдельной папке с датой и временем внутри `target/portable`. Точный путь выводится в конце сборки.

Для запуска откройте `VHdiagram.exe`. Для переноса на другой компьютер скопируйте всю папку `VHdiagram` вместе с каталогами `app` и `runtime`.
