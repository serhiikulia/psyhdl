# Перший експеримент

[English version](../en/tutorial.md) · [Довідник](reference.md) · [Специфікація](specification.md)

## Встановлення

Розпакуйте PsyHDL 1.0 і встановіть JDK 25. У каталозі проєкту запустіть:

```sh
./bin/psyhdl --version
```

У Windows використовуйте `bin/psyhdl.bat`. Архів містить CLI, ANTLR Runtime, приклади, документацію та код стандартної бібліотеки. Для збірки з вихідного коду потрібні JDK 25, Gradle Wrapper і C23-компілятор для повної перевірки нативного backend.

## Запуск моделі

```sh
./bin/psyhdl check examples/fear.psy
./bin/psyhdl run examples/fear.psy > fear.csv
./bin/psyhdl view examples/fear.psy
```

Модель задає вхід загрози, стан страху та параметри чутливості й згасання. Стимул дорівнює нулю до 1 с, стає одиницею до 5 с, потім повертається до нуля.

```psy
module Fear {
    input signal threat;
    state fear = 0;
    parameter sensitivity = 0.8;
    parameter decay = 0.4;

    continuous {
        d(fear)/dt =
            sensitivity * threat * (1 - fear)
            - decay * fear;
    }
}

experiment Pulse {
    at 1s threat = 1;
    at 5s threat = 0;
    run 15s step 100ms;
}
```

Знайдіть у CSV рядки для 5 і 15 секунд. Зменште decay удвічі, повторіть run і порівняйте згасання. Зменште крок до 50 мс та перевірте зміну числового наближення.

## Додайте гіпотезу

Відкрийте файл у редакторі:

```sh
./bin/psyhdl studio examples/fear.psy
```

Додайте поріг і перевірку до experiment:

```psy
when fear crosses above 0.7 {
    emit alarm;
}

experiment Pulse {
    at 1s threat = 1;
    at 5s threat = 0;
    assert always { fear >= 0 && fear <= 1; }
    assert eventually within 3s { fired(alarm); }
    run 15s step 100ms;
}
```

Натисніть «Перевірки» у Studio або запустіть команду `test`. Якщо збільшити крок так, що перетин відбудеться після дедлайну, перевірка поверне FAIL.

## Інші приклади

- `examples/conditioning.psy` — пам’ять і навчання.
- `examples/relationship.psy` — взаємодія агентів.
- `examples/emotional_state.psy` — неперервні величини та скінченний автомат.
- `examples/hypotheses.psy` — 1000 повторів і статистична перевірка.
- `examples/project/main.psy` — локальна багатофайлова бібліотека.

Коефіцієнти в прикладах гіпотетичні. Перевірки підтверджують властивості симуляції за заданих рівнянь та входів. Для висновків про людей потрібні спостереження й незалежна оцінка моделі.
