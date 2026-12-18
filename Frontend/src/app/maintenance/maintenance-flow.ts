import { ApiError } from './maintenance.models';

/**
 * « Coulisses » : pour chaque action de l'utilisateur, la liste des étapes que la requête
 * traverse dans l'architecture StayEasy. Le panneau Coulisses les anime une par une.
 *
 * Les étapes décrivent ce que fait VRAIMENT le code Java (MaintenanceService) :
 * on s'en sert pour expliquer, et on marque en rouge l'étape où une erreur s'est produite.
 */

export type NodeId = 'angular' | 'gateway' | 'eureka' | 'maintenance' | 'mysql'
  | 'accommodation' | 'rabbitmq' | 'notification';

export type StepState = 'wait' | 'ok' | 'warn' | 'error' | 'skip';

/** Ce qui peut échouer à une étape (sert à placer l'erreur au bon endroit). */
type FailTag = 'network' | 'route' | 'validation' | 'find' | 'rule' | 'feign-get';

export interface FlowStep {
  from: NodeId;
  to: NodeId;
  /** http, lookup (Eureka), feign (OpenFeign), sql, amqp (RabbitMQ), rule (règle métier), check (vérification). */
  kind: 'http' | 'lookup' | 'feign' | 'sql' | 'amqp' | 'rule' | 'check';
  title: string;
  detail: string;
  state: StepState;
  /** Message affiché sous l'étape (erreur, avertissement, résultat de vérification). */
  note?: string;
  tag?: FailTag;
}

export interface FlowTrace {
  id: number;
  label: string;
  method: string;
  path: string;
  status: number | null;
  ms: number | null;
  steps: FlowStep[];
  /** Résumé en une phrase, affiché en haut du panneau. */
  summary: string;
  done: boolean;
}

export type FlowAction = 'list' | 'create' | 'details' | 'update' | 'delete' | 'assign'
  | 'start' | 'cancel' | 'complete' | 'reopen';

const step = (from: NodeId, to: NodeId, kind: FlowStep['kind'], title: string, detail: string,
              tag?: FailTag): FlowStep => ({ from, to, kind, title, detail, state: 'wait', tag });

/** Les 3 premières étapes, communes à TOUTES les requêtes. */
function entry(method: string, path: string): FlowStep[] {
  return [
    step('angular', 'gateway', 'http', `${method} ${path}`,
      'Angular envoie la requête à l’API Gateway (port 9000) : c’est la seule porte d’entrée du backend.', 'network'),
    step('gateway', 'eureka', 'lookup', 'Où se trouve « maintenance » ?',
      'La route /api/maintenances/** pointe vers lb://maintenance. La Gateway demande l’adresse à Eureka '
      + 'et choisit une instance (load balancing round robin).'),
    step('gateway', 'maintenance', 'http', 'Requête transmise à Maintenance',
      'La Gateway relaie la requête au microservice Maintenance (port 8083). Le Controller la reçoit.', 'route'),
  ];
}

const FIND = step('maintenance', 'mysql', 'sql', 'SELECT … WHERE id = ?',
  'Le Service relit la demande dans MySQL (repository.findById). Inexistante → 404.', 'find');

const FEIGN_LOOKUP = step('maintenance', 'eureka', 'lookup', 'Où se trouve « accommodation » ?',
  'OpenFeign utilise aussi Eureka : @FeignClient(name = "accommodation") donne le nom, Eureka donne l’adresse.');

const roomUpdate = (status: string) => step('maintenance', 'accommodation', 'feign', `PUT /api/rooms/{id}/status → ${status}`,
  `Appel OpenFeign NON bloquant : la chambre passe ${status} chez Accommodation. S’il échoue, `
  + 'la demande reste valide et roomSyncPending = true.');

/** Étapes propres à chaque action. */
function actionSteps(action: FlowAction, ctx: { roomId?: number; reporterId?: string }): FlowStep[] {
  const room = ctx.roomId ?? '{id}';
  switch (action) {
    case 'list':
      return [step('maintenance', 'mysql', 'sql', 'SELECT * FROM maintenance',
        'Spring Data JPA lit toutes les demandes dans la base maintenance_db.')];
    case 'reopen':
      return [
        FIND,
        step('maintenance', 'maintenance', 'rule', '→ PENDING autorisé ?',
          'Jamais : le cycle de vie avance toujours (MaintenanceStatus.canMoveTo). Le backend répond 409.', 'rule'),
        step('maintenance', 'mysql', 'sql', 'UPDATE … status = PENDING', 'Cette étape n’est jamais atteinte.'),
      ];
    case 'create':
      return [
        step('maintenance', 'maintenance', 'rule', 'Validation des champs (@Valid)',
          'Titre, type, chambre et demandeur sont obligatoires. Sinon → 400.', 'validation'),
        FEIGN_LOOKUP,
        step('maintenance', 'accommodation', 'feign', `GET /api/rooms/${room}`,
          'SCÉNARIO 1 (synchrone) : on ATTEND la réponse d’Accommodation. La chambre existe ? '
          + 'Sinon → 404. Accommodation arrêté → 503.', 'feign-get'),
        step('maintenance', 'mysql', 'sql', 'INSERT INTO maintenance',
          'La demande est enregistrée avec le statut PENDING et la date du signalement.'),
        roomUpdate('EN_MAINTENANCE'),
        step('maintenance', 'rabbitmq', 'amqp', 'Publie « maintenance.created »',
          'SCÉNARIO 2 (asynchrone) : événement envoyé sur l’exchange stayeasy.events, sans attendre de réponse. '
          + 'Aucune file n’écoute « created » : RabbitMQ le jette (Unroutable). C’est normal.'),
        step('angular', 'accommodation', 'check', 'Vérification de la chambre',
          'Angular relit la chambre chez Accommodation pour prouver qu’elle est bien EN_MAINTENANCE.'),
      ];
    case 'details':
      return [
        FIND,
        FEIGN_LOOKUP,
        step('maintenance', 'accommodation', 'feign', `GET /api/rooms/${room}`,
          'SCÉNARIO 1 : la demande est ENRICHIE avec les données de la chambre, lues chez Accommodation.', 'feign-get'),
      ];
    case 'update':
      return [
        step('maintenance', 'maintenance', 'rule', 'Validation des champs (@Valid)',
          'Le titre est obligatoire, la description fait au plus 1000 caractères. Sinon → 400.', 'validation'),
        FIND,
        step('maintenance', 'maintenance', 'rule', 'Demande non clôturée ?',
          'Une demande terminée ou annulée ne peut plus être modifiée → 409.', 'rule'),
        step('maintenance', 'mysql', 'sql', 'UPDATE maintenance SET title, type…', 'Les nouvelles valeurs sont enregistrées.'),
      ];
    case 'delete':
      return [
        FIND,
        step('maintenance', 'mysql', 'sql', 'DELETE FROM maintenance', 'La demande est supprimée de la base.'),
        roomUpdate('DISPONIBLE'),
      ];
    case 'assign':
      return [
        FIND,
        step('maintenance', 'maintenance', 'rule', 'Demande non clôturée ?',
          'On ne peut plus affecter de technicien à une demande terminée ou annulée → 409.', 'rule'),
        step('maintenance', 'mysql', 'sql', 'UPDATE … assigned_technician_id', 'Le technicien est enregistré sur la demande.'),
      ];
    case 'start':
      return [
        FIND,
        step('maintenance', 'maintenance', 'rule', 'PENDING → IN_PROGRESS autorisé ?',
          'Règle du cycle de vie (MaintenanceStatus.canMoveTo) + un technicien doit être affecté. Sinon → 409.', 'rule'),
        step('maintenance', 'mysql', 'sql', 'UPDATE … status = IN_PROGRESS', 'L’intervention démarre.'),
      ];
    case 'cancel':
      return [
        FIND,
        step('maintenance', 'maintenance', 'rule', '→ CANCELLED autorisé ?',
          'Seule une demande PENDING ou IN_PROGRESS peut être annulée. Sinon → 409.', 'rule'),
        step('maintenance', 'mysql', 'sql', 'UPDATE … status = CANCELLED', 'La demande est annulée.'),
        roomUpdate('DISPONIBLE'),
      ];
    case 'complete':
      return [
        FIND,
        step('maintenance', 'maintenance', 'rule', 'IN_PROGRESS → COMPLETED autorisé ?',
          'Seule une intervention EN COURS peut être terminée. Sinon → 409.', 'rule'),
        step('maintenance', 'mysql', 'sql', 'UPDATE … status = COMPLETED, completed_at', 'La date de fin est enregistrée.'),
        roomUpdate('DISPONIBLE'),
        step('maintenance', 'rabbitmq', 'amqp', 'Publie « maintenance.completed »',
          'SCÉNARIO 2 : RabbitTemplate.convertAndSend(stayeasy.events, maintenance.completed, événement JSON). '
          + 'Maintenance n’attend pas : la réponse HTTP part tout de suite.'),
        step('rabbitmq', 'notification', 'amqp', 'notification.queue → @RabbitListener',
          'La file notification.queue est liée à « maintenance.completed ». Notification consomme le message '
          + 'et enregistre une notification pour le client.'),
        step('angular', 'notification', 'check', `Vérification chez ${ctx.reporterId ?? 'le client'}`,
          'Angular interroge Notification pour prouver que le message est bien arrivé.'),
      ];
  }
}

let nextTraceId = 1;

export function createTrace(action: FlowAction, label: string, method: string, path: string,
                            ctx: { roomId?: number; reporterId?: string } = {}): FlowTrace {
  return {
    id: nextTraceId++, label, method, path, status: null, ms: null, done: false,
    steps: [...entry(method, path), ...actionSteps(action, ctx)].map(s => ({ ...s })),
    summary: 'Requête en cours…',
  };
}

/** Réponse reçue : toutes les étapes « backend » passent au vert (les vérifications restent en attente). */
export function succeed(trace: FlowTrace, status: number | null, ms: number | null, summary: string): void {
  trace.status = status;
  trace.ms = ms;
  trace.summary = summary;
  trace.steps.forEach(s => { if (s.kind !== 'check' && s.state === 'wait') s.state = 'ok'; });
  trace.done = !trace.steps.some(s => s.state === 'wait');
}

/**
 * Erreur reçue : on trouve l'étape responsable grâce au code HTTP,
 * on la met en rouge avec le message du backend ; les étapes suivantes n'ont pas eu lieu.
 */
export function fail(trace: FlowTrace, error: ApiError, ms: number | null): void {
  trace.status = error.status;
  trace.ms = ms;
  const tag = failTag(error);
  let index = trace.steps.findIndex(s => s.tag === tag);
  if (index < 0) index = trace.steps.findIndex(s => s.tag === 'route');
  trace.steps.forEach((s, i) => {
    if (i < index) s.state = 'ok';
    else if (i === index) { s.state = 'error'; s.note = error.message; }
    else s.state = 'skip';
  });
  if (error.fromGateway && error.status !== 0) {
    trace.steps[1].state = 'warn';
    trace.steps[1].note = 'Eureka ne connaît aucune instance disponible de ce service.';
  }
  trace.summary = explainError(error);
  trace.done = true;
}

/** Termine une étape de vérification (« check »). */
export function finishCheck(trace: FlowTrace, state: StepState, note: string): void {
  const check = trace.steps.find(s => s.kind === 'check');
  if (check) { check.state = state; check.note = note; }
  trace.done = !trace.steps.some(s => s.state === 'wait');
}

/** Met un avertissement sur une étape (ex. synchronisation de la chambre échouée). */
export function warnStep(trace: FlowTrace, titleStart: string, note: string): void {
  const s = trace.steps.find(x => x.title.startsWith(titleStart));
  if (s) { s.state = 'warn'; s.note = note; }
}

function failTag(error: ApiError): FailTag {
  if (error.status === 0) return 'network';
  if (error.fromGateway) return 'route';
  if (error.status === 400) return 'validation';
  if (error.status === 409) return 'rule';
  if (error.status === 404) return /chambre/i.test(error.message) ? 'feign-get' : 'find';
  if (error.status === 502 || error.status === 503) return 'feign-get';
  return 'route';
}

/** Une phrase simple pour expliquer l'erreur. */
export function explainError(error: ApiError): string {
  if (error.status === 0) return 'Pas de réponse : la Gateway n’est pas démarrée (lancez LANCER-StayEasy.bat).';
  if (error.fromGateway) return `${error.status} renvoyé par la Gateway : le microservice visé n’est pas disponible dans Eureka.`;
  switch (error.status) {
    case 400: return '400 : données refusées par la validation. Corrigez le formulaire.';
    case 404: return /chambre/i.test(error.message)
      ? '404 via OpenFeign : Accommodation ne connaît pas cette chambre, la demande est refusée.'
      : '404 : cette demande n’existe pas (ou plus).';
    case 409: return '409 : règle du cycle de vie non respectée. Le backend protège les données.';
    case 502: return '502 : Accommodation a répondu, mais sa réponse est illisible.';
    case 503: return '503 : Accommodation est injoignable. Maintenance refuse la demande au lieu d’attendre indéfiniment.';
    default: return `Erreur ${error.status}.`;
  }
}
