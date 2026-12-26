# Схемы REE в JSON

Каждый `*.json` в этой папке (`config/archaiclib/schematics/`, подпапки тоже читаются) — это
**модуль**: деталь со своими выводами, корпусом, внешним видом и схемой внутри. Модуль ставится в
мир как обычная деталь, провода подключаются к его выводам, внутри симулируется вся схема.

После правки файла: **`/ree schematics reload`** — уже поставленные модули подхватят изменения.
Ошибки: `/ree schematics errors` (и лог). Выдать модуль: `/ree schematics give <id> [кол-во]`,
или творческая вкладка IC2.

## Главное правило: JSON важнее реализма

Все значения используются **как написано**. Никаких скрытых ограничений, авто-ESR, «реалистичных»
рейтингов и авто-сгорания. Конденсатор на 1000 Ф и 100 кВ — просто работает. Компонент ломается
**только** если в файле заданы пределы (`maxVoltage`, `maxCurrent`, …) или тепловая модель.

Отказы бывают только из-за геометрии/соединений: выводы, касающиеся друг друга (замкнулись бы
проводами), несуществующие компоненты, пропущенные обязательные значения.

## Формат

```jsonc
{
  "id": "my_module",               // обязателен: a-z, 0-9, _
  "name": "Мой модуль",
  "description": ["строка подсказки", "ещё строка"],
  "color": "#303440",              // цвет корпуса по умолчанию

  "pins": [                        // ТОЧКИ СВЯЗИ — сюда цепляются провода
    { "name": "+",  "at": [0, 0], "polarity": "+" },   // polarity необязательна
    { "name": "-",  "at": [4, 0], "polarity": "-" }
  ],
  "body": { "from": [1, 0, 0], "to": [3, 0, 1] },     // или список ячеек [[x,y,z], ...]

  "components": [ /* см. ниже */ ],
  "controls":   [ /* регуляторы в GUI */ ],
  "readouts":   [ /* до 6 показаний в GUI */ ],
  "display":    { "voltage": ["+", "-"], "current": "R1" },
  "toggle":     "SW1",             // ПКМ по модулю переключает этот switch
  "thermal":    { "rth": 10, "cth": 50, "maxTemperature": 150 },   // модуль целиком, необязательно
  "model":      [ /* свой внешний вид, необязательно */ ]
}
```

### Координаты
Локальная сетка в пикселях: `x` — вдоль детали (слева направо, как игрок смотрит при установке),
`y` — поперёк в плоскости поверхности, `z` — вверх от поверхности. Выводы всегда на `z = 0`
(слой, где лежат провода). Между выводами должна быть хотя бы одна клетка. Если `body` не задан —
корпусом становится прямоугольник между выводами.

### Значения и единицы
Число (в СИ) или строка с приставкой и единицей: `"4.7k"`, `"4.7 kΩ"`, `"100uF"`, `"100 µF"`,
`"100kV"`, `"20mA"`, `"50Hz"`, `"3Ah"`, `"500mAh"`, `"15Wh"`, `"40kJ"`, `"80%"`, `"90deg"`.
`M` — мега, `m` — милли.

### Цепи (nets)
Компоненты соединяются **именами цепей**. Имя вывода — это цепь вывода; любое другое имя —
внутренняя цепь модуля (создаётся автоматически).

## Компоненты

Общие необязательные поля любого компонента:

| поле | смысл |
|---|---|
| `maxVoltage` | пиковое напряжение, выше — отказ |
| `maxReverseVoltage` | обратное (среднее) напряжение, выше — отказ (полярные элементы) |
| `maxCurrent` | действующий ток, выше — отказ |
| `maxPower` | мощность нагрева, выше — отказ |
| `thermal` | `{ "rth": K/W, "cth": J/K, "maxTemperature": °C }` — свой нагрев |
| `failMode` | `"open"` (обрыв, по умолчанию) или `"short"` (замыкание) |

| type | соединение | свойства |
|---|---|---|
| `resistor` | `between: [a, b]` | `resistance` |
| `capacitor` | `between: [+, -]` | `capacitance` **или** `energy` + `voltage` (C = 2E/V²); `esr`, `leakage`, `initialVoltage`. Держит заряд. |
| `inductor` | `between: [a, b]` | `inductance`; `resistance`, `initialCurrent` |
| `diode` | `between: [анод, катод]` | `vf` при `if` (по умолч. 0.7 В @ 10 мА) или `saturationCurrent`; `emission`, `resistance`, `breakdown` |
| `zener` | `between: [анод, катод]` | как diode + `zenerVoltage` (при токе `if`) |
| `led` | `between: [анод, катод]` | как diode (по умолч. 2 В @ 20 мА) + `color`, `nominalCurrent` (100 % яркости) |
| `npn` / `pnp` | `c`, `b`, `e` | `beta`, `betaReverse`, `saturationCurrent`, `baseResistance` |
| `vsource` | `between: [+, -]` | `voltage` (для sine — действующее); `waveform`: dc / sine / square; `frequency`, `duty`, `phase`, `offset`, `resistance` |
| `isource` | `between: [откуда, куда]` | `current` |
| `battery` | `between: [+, -]` | `voltage`; `emptyVoltage`, `capacity` (Ah) или `energy`, `resistance`, `charge` (0–1 или %), `rechargeable`. Без ёмкости — бесконечная. |
| `switch` | `between: [a, b]` | `closed`, `resistance` |
| `fuse` | `between: [a, b]` | `tripCurrent`; `tripTime` (сек перегрузки до срабатывания), `resistance` |
| `transformer` | `primary: [p1, p2]`, `secondary: [s1, s2]` | `inductance` (первичная), `ratio` (Ns/Np) или `secondaryInductance`; `coupling`, `primaryResistance`, `secondaryResistance` |

## Регуляторы (`controls`)

```jsonc
{ "label": "Сопротивление", "component": "R1", "property": "resistance", "series": "E12" }
{ "label": "Шаг",   "component": "V1", "property": "voltage", "step": "0.5", "min": 0, "max": 50 }
{ "label": "Режим", "component": "T1", "property": "secondaryInductance",
  "options": [ { "label": "10:1", "value": "50mH" }, { "label": "2:1", "value": "1.25H" } ] }
{ "label": "Питание", "component": "SW1", "property": "closed" }        // вкл/выкл
{ "label": "Форма",   "component": "V1",  "property": "waveform" }      // DC/Sine/Square
```
`series`: `E6`, `E12`, `E24`, `DECADE`; `step` — линейный шаг. Регулировать можно любое числовое
свойство компонента, включая пределы (`maxVoltage` и т. п.).

## Показания (`readouts`, до 6)

```jsonc
{ "label": "Заряд",    "component": "C1",  "quantity": "state" }       // V конденсатора, A катушки, % батареи
{ "label": "Энергия",  "component": "C1",  "quantity": "energy" }
{ "label": "Ток",      "component": "R1",  "quantity": "current" }     // также voltage, power, temperature, brightness
{ "label": "Выход",    "nets": ["out", "gnd"], "quantity": "mean" }   // voltage (RMS) | mean | peak
```
Верхние строки GUI (напряжение/ток) берутся из `display`; по умолчанию — между первыми двумя
выводами и ток первого компонента на первом выводе. Мощность = суммарный нагрев модуля.

## Внешний вид (`model`)

```jsonc
"model": [
  { "from": [1, 0.1, 0], "to": [4, 0.9, 1.5], "color": "#1F3A7A" },
  { "from": [2, 0.3, 1.5], "to": [3, 0.7, 2], "color": "#401010", "lit": "#FF3020", "litBy": "LED1" }
]
```
Координаты в пикселях (клетка 0 = от 0 до 1). `lit` + `litBy` — блок светится вместе с указанным
LED (до 4 независимых светодиодов). Без `model` рисуется корпус по ячейкам, выводы и линзы LED.
