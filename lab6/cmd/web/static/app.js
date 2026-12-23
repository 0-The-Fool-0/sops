const $ = id => document.getElementById(id)
const fmt = n => n.toLocaleString('ru-RU')
const money = n => fmt(n) + ' BYN'
const number = id => 'Лот № ' + String(id).padStart(3, '0')
const esc = s => String(s).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;')
const icons = {box:'Посылка', camera:'Камера', record:'Проигрыватель', lamp:'Лампа', watch:'Часы'}
const clock = '<svg><use href="#clock"/></svg>'
const stamp = e => new Date(e.at).toLocaleString('ru-RU', {day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit'})
let lots = [], current, closed = false, journal = false, refreshID = 0
let bidder = sessionStorage.getItem('bidder') || 'Алексей'
let noticeTimer, closingId, lastList

function profile() {
  $('profile').querySelector('strong').textContent = bidder
  $('profile').querySelector('span').textContent = bidder[0].toUpperCase()
}
function notice(message, error = false) {
  const box = $('notice')
  const parent = document.querySelector('dialog[open]') || document.body
  parent.append(box)
  box.textContent = message
  box.classList.toggle('error', error)
  box.hidden = false
  clearTimeout(noticeTimer)
  noticeTimer = setTimeout(() => box.hidden = true, 4000)
}
async function api(path, data) {
  const response = await fetch('/api/' + path, data && {
    method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify(data)
  })
  if (!response.ok) throw Error((await response.text()).trim() || 'Ошибка запроса')
  return response.json()
}
function remaining(lot) {
  const seconds = Math.ceil((Date.parse(lot.endsAt) - Date.now()) / 1000)
  if (lot.closed) return lot.leader ? 'Продан' : 'Без ставок'
  if (seconds <= 0) return 'Завершение…'
  const days = Math.floor(seconds / 86400)
  const time = [Math.floor(seconds / 3600) % 24, Math.floor(seconds / 60) % 60, seconds % 60]
  return (days ? days + ' д. ' : '') + time.map(n => String(n).padStart(2,'0')).join(':')
}
function tick() {
  for (const node of document.querySelectorAll('[data-time]')) {
    const lot = lots.find(l => l.id === Number(node.dataset.time))
    if (lot) node.textContent = remaining(lot)
  }
  if (current) {
    $('timer').textContent = remaining(current)
    $('place').disabled = current.closed || Date.now() >= Date.parse(current.endsAt)
  }
}
function select(id) {
  const lot = lots.find(l => l.id === id)
  if (!lot) return
  closed = lot.closed
  current = undefined
  showLots(lot.id)
  $('auctions').classList.add('selected')
  showJournal(false)
  window.scrollTo(0, 0)
}
function filter(done) {
  current = undefined
  closed = done
  $('auctions').classList.remove('selected')
  showLots()
  refresh()
}
function showLots(id = current?.id) {
  const next = lots.find(l => l.id === id) || lots.find(l => l.closed === closed)
  if (next) closed = next.closed
  $('openFilter').classList.toggle('on', !closed)
  $('closedFilter').classList.toggle('on', closed)
  $('openFilter').querySelector('span').textContent = lots.filter(l => !l.closed).length
  $('closedFilter').querySelector('span').textContent = lots.filter(l => l.closed).length
  const entries = lots.filter(l => l.closed === closed)
  const html = entries.map(l => `
    <button class="item ${l.id === next.id ? 'chosen' : ''}" data-id="${l.id}">
      <img class="${l.art}" src="art/${l.art}.svg" alt="">
      <span><strong>${esc(l.title)}</strong><b>${money(l.price)}</b>
      <span class="time">${closed ? '' : clock}<span data-time="${l.id}">${remaining(l)}</span></span></span>
    </button>`).join('')
  const signature = JSON.stringify(entries) + '/' + next?.id
  if (lastList !== signature) {
    $('lots').innerHTML = html
    lastList = signature
  }
  $('detail').hidden = !next
  $('empty').hidden = !!next
  $('empty').textContent = closed ? 'Завершённых торгов пока нет' : 'Активных торгов пока нет. Создайте новый лот.'
  if (!next) { current = undefined; return }
  if (next.id !== current?.id) {
    $('bid').value = next.price + next.step
    $('history').textContent = 'Загрузка истории…'
    $('art').className = next.art
    $('art').querySelector('img').src = 'art/' + next.art + '.svg'
    $('lotId').textContent = number(next.id)
    $('title').textContent = next.title
    $('description').textContent = next.description
  } else if (current.price !== next.price && +$('bid').value <= current.price + current.step) {
    $('bid').value = next.price + next.step
  }
  current = next
  $('state').textContent = closed ? 'Торги завершены' : 'Идут торги'
  $('state').classList.toggle('closed',closed)
  $('timer').parentElement.hidden = closed
  $('amount').textContent = money(next.price)
  $('priceLabel').textContent = next.bids ? (closed ? 'Итоговая цена' : 'Текущая цена') : 'Стартовая цена'
  $('leaderLabel').textContent = closed ? 'Победитель' : 'Лидер'
  $('leader').textContent = next.leader || '—'
  $('step').textContent = 'Шаг от ' + money(next.step)
  $('bid').min = next.price + next.step
  $('bidForm').hidden = closed
  $('finish').hidden = closed
  $('result').hidden = !closed
  $('result').textContent = next.leader ? 'Победитель — ' + next.leader + '. Цена продажи — ' + money(next.price) + '.' : 'Ставок не было. Лот не продан.'
  $('total').textContent = next.bids
  tick()
}
function drawHistory(events) {
  const bids = events.filter(e => e.kind === 'BidPlaced')
  $('history').innerHTML = bids.map(e => `
    <div class="row">
      <span class="avatar">${esc(e.actor[0].toUpperCase())}</span>
      <strong>${esc(e.actor)}</strong>
      <time>${stamp(e)}</time><b>${money(e.price)}</b>
    </div>`).join('') || (current.bids ? 'Ожидаем события ставок…' : 'Ставок пока нет')
}
function drawEvents(events) {
  const labels = {LotCreated:'Лот открыт', BidPlaced:'Ставка принята', LotClosed:'Торги завершены'}
  $('events').innerHTML = events.map(e => `
    <button class="event" data-id="${e.lotId}">
      <time>${stamp(e)}</time>
      <span><b>${esc(e.title)}</b><small>${number(e.lotId)}</small></span>
      <span>${labels[e.kind]}<small>${e.kind}</small></span>
      <span>${esc(e.actor || '—')}</span><b>${money(e.price)}</b>
    </button>`).join('') || 'В журнале пока пусто'
}
async function refresh() {
  const id = ++refreshID
  try {
    const updated = await api('lots')
    if (id !== refreshID) return
    lots = updated
    if (!current && !lastList && updated.length && updated.every(l => l.closed)) closed = true
    showLots()
    $('warning').hidden = true
  } catch {
    if (id !== refreshID) return
    $('warning').textContent = 'Сервис торгов недоступен. Повторяем подключение…'
    $('warning').hidden = false
    return
  }
  if (!journal && !current) return
  try {
    const events = await api(journal ? 'events' : 'events?lot=' + current.id)
    if (id === refreshID) journal ? drawEvents(events) : drawHistory(events)
  } catch {
    if (id === refreshID) $(journal ? 'events' : 'history').textContent = 'Журнал временно недоступен'
  }
}
function showJournal(show) {
  journal = show
  $('eventsTab').classList.toggle('current', show)
  $('auctionsTab').classList.toggle('current', !show)
  $('journal').hidden = !show
  $('auctions').hidden = show
  refresh()
}
function submit(form, action) {
  $(form).onsubmit = async e => {
    e.preventDefault()
    const button = e.submitter
    if (button) button.disabled = true
    try {
      await action()
    } catch (error) {
      notice(error.message, true)
    } finally {
      if (button) button.disabled = false
      refresh()
    }
  }
}

$('artOptions').innerHTML = Object.entries(icons).map(([art,label]) => `
  <label title="${label}"><input type="radio" name="art" value="${art}" ${art==='box'?'checked':''}>
  <img class="${art}" src="art/${art}.svg" alt="${label}"></label>`).join('')
for (const el of document.querySelectorAll('.close')) el.onclick = () => el.closest('dialog').close()
for (const el of [$('lots'), $('events')]) el.onclick = e => {
  const item = e.target.closest('[data-id]')
  if (item) select(+item.dataset.id)
}
$('openFilter').onclick = () => filter(false)
$('closedFilter').onclick = () => filter(true)
$('return').onclick = () => $('auctions').classList.remove('selected')
$('eventsTab').onclick = () => showJournal(true)
$('auctionsTab').onclick = () => showJournal(false)
$('newLot').onclick = () => $('create').showModal()
$('profile').onclick = () => {
  $('name').value = bidder
  $('person').showModal()
  $('name').select()
}
$('finish').onclick = () => {
  closingId = current.id
  $('prompt').textContent = 'Лот «' + current.title + '» закроется. Новые ставки будут недоступны.'
  $('confirm').showModal()
}
$('minus').onclick = () => $('bid').value = Math.max(+$('bid').min, +$('bid').value - current.step)
$('more').onclick = () => $('bid').value = Math.min(1000000000, +$('bid').value + current.step)
submit('personForm', async () => {
  const value = $('name').value.trim()
  if (!value) throw Error('Введите имя участника')
  bidder = value
  sessionStorage.setItem('bidder',bidder)
  profile()
  $('person').close()
})
submit('createForm', async () => {
  const body = Object.fromEntries(new FormData($('createForm')))
  for (const k of ['starting','step','seconds']) body[k] = +body[k]
  const lot = await api('lots', body)
  $('create').close()
  $('createForm').reset()
  lots.unshift(lot)
  select(lot.id)
  notice('Торги открыты')
})
submit('bidForm', async () => {
  const result = await api('lots/' + current.id + '/bids', {bidder, amount:+$('bid').value})
  if (current?.id === result.id) $('bid').value = result.price + result.step
  notice('Ставка принята — ' + money(result.price))
})
submit('closeForm', async () => {
  const result = await api('lots/' + closingId + '/close', {})
  $('confirm').close()
  notice(result.leader ? 'Победитель — ' + result.leader : 'Лот закрыт без ставок')
})
profile()
refresh()
setInterval(tick, 1000)
setInterval(() => { if (!document.hidden) refresh() }, 2000)
document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh() })
