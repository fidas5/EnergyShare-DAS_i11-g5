import { day } from './data'
export const fields = {
  readings: [
    ['readingDate', 'Date du relevé', 'date'],
    ['productionKwh', 'Production (kWh)', 'number', 0],
    ['consumptionKwh', 'Consommation (kWh)', 'number', 0],
  ],
  balances: [
    ['periodStart', 'Du', 'date'],
    ['periodEnd', 'Au', 'date'],
  ],
  alerts: [
    ['alertType', 'Type'],
    ['message', 'Message'],
    ['severity', 'Gravité', ['INFO', 'WARNING', 'CRITICAL']],
    ['status', 'État', ['UNREAD', 'READ', 'ARCHIVED']],
  ],
  users: [
    ['firstName', 'Prénom'],
    ['lastName', 'Nom'],
    ['email', 'E-mail', 'email'],
    ['phone?', 'Téléphone', 'tel'],
  ],
  households: [
    ['name', 'Nom du foyer'],
    ['address', 'Adresse'],
    ['city', 'Ville'],
    ['governorate?', 'Gouvernorat'],
    ['participationStatus', 'Participation', ['PENDING', 'ACTIVE', 'SUSPENDED']],
    ['willingToShareSurplus', 'Partager le surplus', 'checkbox'],
    ['minPricePerKwh?', 'Prix minimum (DT/kWh)', 'number', 0],
  ],
  'solar-installations': [
    ['householdId', 'Foyer n°', 'number', 1, 1],
    ['capacityKw', 'Puissance (kW)', 'number', 0.001],
    ['panelCount?', 'Nombre de panneaux', 'number', 1, 1],
    ['inverterType?', 'Onduleur'],
    ['installationDate?', 'Date de pose', 'date'],
    ['active', 'Active', 'checkbox'],
  ],
  offers: [
    ['quantityKwh', 'Quantité (kWh)', 'number', 0.001],
    ['pricePerKwh', 'Prix (DT/kWh)', 'number', 0.001],
  ],
  requests: [
    ['requestedKwh', 'Quantité souhaitée (kWh)', 'number', 0.001],
    ['maxPrice', 'Prix maximum (DT/kWh)', 'number', 0.001],
  ],
}
for (const key of ['offers', 'requests'])
  fields[key].push(
    ['zone', 'Zone'],
    ['startTime', 'Début', 'datetime-local'],
    ['endTime', 'Fin', 'datetime-local'],
  )
export function editForm(title, resource, item, payload = {}, initial = {}) {
  const key = resource.split('/').at(-1)
  const editing = item?.id != null
  return {
    title,
    url: resource + (editing ? '/' + item.id : ''),
    method: editing ? 'put' : 'post',
    initial: item || initial,
    fields: fields[key],
    payload,
  }
}
export function readingForm(id, item) {
  return editForm(
    item ? 'Modifier le relevé' : 'Ajouter un relevé',
    'energy/readings',
    item,
    { householdId: id },
    { readingDate: day() },
  )
}
export function remove(url, title = 'Supprimer cet élément ?') {
  return { url, title, method: 'delete', body: 'Cette action est définitive.', submit: 'Confirmer' }
}
