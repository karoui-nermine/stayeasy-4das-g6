const PHOTO_IDS: Record<string, string> = {
  hammamet: '1507525428034-b723cf961d3e',
  tunis: '1505693416388-ac5ce068fe85',
  tozeur: '1509316785289-025f5b846b35',
  tabarka: '1566073771259-6a8506099945',
  'sidi bou said': '1523217582562-09d0def993a6',
  'ain draham': '1520250497591-112f2f40a3f4',
  djerba: '1566073771259-6a8506099945',
  default: '1600585154340-be6161a56a0c',
};

export function destinationPhotoUrl(city?: string | null, width = 1000): string {
  const normalizedCity = (city ?? '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase();
  const photoId = Object.entries(PHOTO_IDS)
    .find(([location]) => location !== 'default' && normalizedCity.includes(location))?.[1]
    ?? PHOTO_IDS.default;
  return `https://images.unsplash.com/photo-${photoId}?w=${width}&q=80&auto=format&fit=crop`;
}
