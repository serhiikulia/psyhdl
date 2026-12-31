# Короткий довідник PsyHDL 1.1

[Специфікація](specification.md) · [Перший експеримент](tutorial.md) · [English](../en/reference.md)

## Структура файлу

```psy
import psy.emotions.Fear;
type Activation = real [0..1];

agent Person {
    input signal stimulus: Activation clamp;
    parameter sensitivity = 0.8;
    state fear: Activation clamp = 0;
    memory association: real [0..1] clamp = 0.1;
    continuous { d(fear)/dt = sensitivity * stimulus - fear; }
    stimulus -> fear weight sensitivity delay 100ms;
    when fear crosses above 0.7 { emit alarm after 200ms; }
    on alarm { association += 0.1; }
    decay association half_life 30s;
}

experiment Study for Person {
    seed 42;
    repeat 100;
    at 1s stimulus = 1;
    at 3s stimulus = 0;
    assert always { fear >= 0 && fear <= 1; }
    assert on alarm { eventually within 5s { fear < 0.2; } }
    assert probability { fear < 0.1; } >= 0.9;
    run 10s step 100ms;
}
```

## Оголошення

| Форма | Значення |
|---|---|
| `input signal x;` | Зовнішній сигнал, початково нуль |
| `state x = 0;` | Динамічний стан, потребує рівняння або вхідного зв’язку |
| `parameter x = 1;` | Сталий у межах повтору, можна вибрати через `normal(mean, sigma)` |
| `memory x = 0;` | Змінюване значення з пам’яттю |
| `state x: real [0..1] clamp = 0;` | Включні межі, режим clamp або типовий strict |
| `parameter tau: time = 500ms;` | Тривалість, що зберігається в секундах |
| `Child instance { p = 1; }` | Екземпляр із перевизначенням параметрів |
| `machine mood { ... }` | Скінченний автомат |

## Динаміка й події

`d(x)/dt = вираз;` використовує секунди. Вирази підтримують числа, шляхи, тривалості, унарний мінус, дужки та `+ - * /`. Пріоритет: унарний мінус, множення, додавання.

`a -> b` додає додатний вплив, а `a -| b` від’ємний до похідної стану b. Додайте `weight значенняАбоПараметр` та `delay інтервал`. Для зв’язку події з входом дочірнього модуля пишіть `event -> child.input [delay інтервал] [pulse інтервал];`. Типова ширина імпульсу — один крок.

`when path crosses above value` та `below` виявляють перетин між сусідніми відліками. `after interval` — одноразовий таймер від початку повтору. Подія спрацьовує відразу, якщо не вказано `emit event after interval;`. `choose { 40%: emit a; 60%: emit b; }` обирає одну гілку під час спрацювання.

Обробники читають спільний знімок. Прирости станів і пам’яті сумуються до перевірки меж. Автомат обирає перший дозволений перехід у порядку коду, а всі автомати змінюють стани одночасно.

## Типи, імпорти та експерименти

`type Name = real [min..max];` створює псевдонім у межах файлу. `clamp` затискає значення, `strict` завершує симуляцію з помилкою. Тип `time` приймає ms, s, min, h, day, week або year. Тиждень дорівнює 7 дням, рік — 365 дням. Повного аналізу розмірностей немає.

Імпорт задається як `import package.Type;`. Простір `psy.` вбудований. Локальний шлях відраховується від каталогу головного файлу. Бібліотека містить імпорти, типи та один компонент.

Експеримент має один необов’язковий `seed`, додатний `repeat`, зміни входів `at час шлях = значення;`, перевірки й рівно один `run тривалість step крок;`. Після run дозволено кінцевий блок перевірок. Час сітки має бути кратним кроку.

## Перевірки й команди

| Перевірка | Значення |
|---|---|
| `assert always { умова; }` | Перевіряє кожний відлік |
| `assert eventually within 5s { умова; }` | Вимагає істинний відлік до включного дедлайну |
| `assert on event { eventually within 5s { умова; } }` | Відкриває вікно при кожному спрацюванні події |
| `assert probability { умова; } >= 0.95;` | Порівнює частку кінцевих значень у повторах |

Умови підтримують порівняння, `&&`, `||`, `!`, дужки та `fired(event)`. Коди виходу команди test: 0 — пройдено, 1 — порушено, 2 — помилка даних або виконання, 3 — висновок неможливий.

```sh
./psy --version
./psy check model.psy
./psy run model.psy > results.csv
./psy test model.psy
./psy view model.psy
./psy studio model.psy
./psy compile model.psy --target c
```

## Темп поширення в мережі

`spread offered -> support per 1week;` додає до похідної support зважене середнє сусідів, поділене на 604800. Період має бути додатним. Типове значення — одна секунда. Див. [приклади громад](social.md).
