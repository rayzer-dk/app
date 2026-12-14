"""Exercise the server build, including the exhibition and lazy routes."""
from pathlib import Path
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
import os

from playwright.sync_api import expect, sync_playwright

project = Path(__file__).resolve().parents[1]
root = project / 'dist'
handler = partial(SimpleHTTPRequestHandler, directory=root)
with ThreadingHTTPServer(('127.0.0.1', 0), handler) as server:
    Thread(target=server.serve_forever, daemon=True).start()
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH'), args=['--no-sandbox'])
        context = browser.new_context(viewport={'width': 390, 'height': 850}, reduced_motion='reduce')
        page = context.new_page()
        errors = []
        page.on('pageerror', lambda error: errors.append(str(error)))
        page.goto(f'http://127.0.0.1:{server.server_port}/index.html')
        expect(page.get_by_role('heading', name='Почему небо светится?')).to_be_visible()
        header = page.locator('#top')
        expect(header.get_by_role('button', name='Настройки', exact=True)).to_be_visible()
        header.get_by_role('button', name='Включить тёмную тему', exact=True).click()
        assert page.evaluate("getComputedStyle(document.documentElement).getPropertyValue('--bg').trim()") == '#111b2b'
        header.get_by_role('button', name='Включить светлую тему', exact=True).click()
        expect(page.locator('html')).to_have_attribute('data-theme', 'light')
        expect(header.get_by_role('button', name='Включить тёмную тему', exact=True)).to_be_focused()
        page.get_by_role('button', name='Исследовать сияние').click()
        expect(page.get_by_role('heading', name='Что такое полярное сияние?')).to_be_visible()
        page.get_by_role('button', name='Сохранить', exact=True).click()
        expect(page.get_by_role('button', name='В избранном', exact=True)).to_have_attribute('aria-pressed', 'true')
        page.get_by_role('button', name='Разобрать цвета сияния').click()
        finish = page.get_by_role('button', name='Найди ответ, чтобы завершить')
        expect(finish).to_be_disabled()
        for color in ('Зелёный', 'Красный', 'Фиолетовый'):
            page.get_by_role('button', name=color).click()
        page.get_by_role('button', name='Азот', exact=True).click()
        expect(finish).to_be_disabled()
        page.get_by_role('button', name='Кислород', exact=True).click()
        expect(page.get_by_role('button', name='Модель изучена')).to_be_visible()

        page.get_by_role('button', name='Поиск', exact=True).click()
        page.get_by_role('searchbox').fill('сияние, полярное')
        expect(page.locator('#results .tile')).to_have_count(1)
        page.get_by_role('button', name='Избранное', exact=True).click()
        expect(page.get_by_role('button', name='Избранное', exact=True)).to_be_focused()
        expect(page.locator('#results .tile')).to_have_count(1)
        page.get_by_role('button', name='Лаборатория', exact=True).click()
        page.get_by_role('button', name='Домашние опыты', exact=False).click()
        page.get_by_role('searchbox').fill('апельсин плавающий')
        expect(page.locator('#labResults .tile')).to_have_count(1)
        page.locator('#labResults .catalog-open').click()
        expect(page.locator('#stepCount')).to_contain_text('0 из 3')
        page.locator('[data-step]').first.check()
        expect(page.locator('#stepCount')).to_contain_text('1 из 3')
        page.get_by_role('button', name='Игры', exact=True).click()
        page.get_by_label('Уровень').select_option('5')
        assert page.evaluate('state.age') == 5
        page.get_by_role('button', name='Задачи', exact=False).click()
        expect(page.get_by_role('button', name='Все навыки', exact=True)).to_be_visible()
        page.get_by_role('button', name='Мини-игры', exact=False).click()
        page.get_by_role('button', name='Найди пары', exact=False).click()
        card = page.locator('.memory-card').first
        card.focus()
        card.press('Enter')
        expect(card).to_be_focused()
        expect(card).to_have_attribute('aria-disabled', 'true')
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
        assert not errors, errors
        page.wait_for_function('navigator.serviceWorker.controller !== null')
        doc = page.goto(f'http://127.0.0.1:{server.server_port}/manifest.webmanifest')
        assert doc and doc.ok and 'manifest' in doc.headers['content-type']
        print('Exhibition, model, search, favourites, lab, game level and keyboard focus OK')
        context.close()

        clean = browser.new_context(service_workers='block', viewport={'width': 390,'height': 850})
        page = clean.new_page()
        requests = []
        page.on('request',lambda request: requests.append(request.url))
        page.goto(f'http://127.0.0.1:{server.server_port}/index.html')
        expect(page.get_by_role('heading',name='Почему небо светится?')).to_be_visible()
        assert not any('/engineering-' in url or '/science-' in url or '/screens-' in url for url in requests)
        page.goto(f'http://127.0.0.1:{server.server_port}/index.html#quakelab')
        expect(page.get_by_role('heading',name='Сейсмическая лаборатория')).to_be_visible()
        assert any('/engineering-' in url for url in requests)
        assert not any('/science-' in url or '/virtual-' in url for url in requests)
        page.get_by_role('button',name='Игры',exact=True).click()
        page.get_by_role('button',name='Подбери механизм',exact=False).click()
        expect(page.get_by_role('heading',name='Подбери механизм')).to_be_visible()
        assert any('/screens-' in url for url in requests)
        for answer in ['Зубчатая передача','Рычаг','Наклонная плоскость','Неподвижный блок']:
            page.get_by_role('button',name=answer,exact=True).click()
            page.locator('[data-round-next]').click()
        expect(page.get_by_text('С первого раза: 4 из 4. Результат сохранён.')).to_be_visible()
        assert page.evaluate("state.extraGames['machine-match:8'].best") == 4
        print('Science chunks and new games load on demand; game progress saved')
        clean.close()

        browser.close()
