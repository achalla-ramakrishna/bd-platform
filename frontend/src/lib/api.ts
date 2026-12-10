// Thin client for the BD Platform API (docs/api/openapi.yaml).

export class ApiError extends Error {
  status: number;
  body: unknown;
  /** Business rules not met (HTTP 422 problem details), one message each. */
  problems: string[];

  constructor(status: number, message: string, body: unknown) {
    super(message);
    this.status = status;
    this.body = body;
    const p = (body as { problems?: unknown } | undefined)?.problems;
    this.problems = Array.isArray(p) ? p.map(String) : [];
  }
}

function csrfToken(): string | undefined {
  const match = document.cookie.split('; ').find((c) => c.startsWith('XSRF-TOKEN='));
  return match ? decodeURIComponent(match.substring('XSRF-TOKEN='.length)) : undefined;
}

/** Always a readable message, even when the body says nothing (HTTP/2 has no status text). */
export function errorMessage(status: number, data: unknown): string {
  const d = data as { detail?: unknown; message?: unknown; error?: unknown } | undefined;
  const given = [d?.detail, d?.message].find((v) => typeof v === 'string' && v.trim());
  if (given) return given as string;
  switch (status) {
    case 401: return 'Your session has ended. Reload the page and sign in again.';
    case 403: return 'Your role cannot do this (HTTP 403).';
    case 404: return 'Not found (HTTP 404).';
    case 413: return 'That is too large to send (HTTP 413). Use fewer or smaller screenshots.';
    case 502: case 503: case 504: return `The server did not answer in time (HTTP ${status}). Try again in a minute.`;
    default: return `Something went wrong on the server (HTTP ${status}). Try again; if it keeps happening, tell an Admin.`;
  }
}

async function request<T>(method: string, path: string, body?: BodyInit | object, accept422 = false): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  let payload: BodyInit | undefined;
  if (body instanceof FormData) {
    payload = body;
  } else if (body instanceof Blob) {
    headers['Content-Type'] = body.type || 'application/octet-stream';
    payload = body;
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  if (method !== 'GET') {
    const token = csrfToken();
    if (token) headers['X-XSRF-TOKEN'] = token;
  }
  const res = await fetch(`/api/v1${path}`, { method, headers, body: payload, credentials: 'same-origin' });
  const text = await res.text();
  let data: unknown;
  try {
    data = text ? JSON.parse(text) : undefined;
  } catch {
    data = undefined; // an HTML or plain-text error page from a proxy
  }
  if (!res.ok && !(accept422 && res.status === 422)) {
    throw new ApiError(res.status, errorMessage(res.status, data), data);
  }
  if (res.ok && text && data === undefined) {
    throw new ApiError(res.status, 'The server sent an answer the page could not read. Reload and try again.', undefined);
  }
  return data as T;
}

export const api = {
  get: <T>(path: string) => request<T>('GET', path),
  put: <T>(path: string, body: object) => request<T>('PUT', path, body),
  post: <T>(path: string, body: object) => request<T>('POST', path, body),
  patch: <T>(path: string, body: object) => request<T>('PATCH', path, body),
  del: <T>(path: string) => request<T>('DELETE', path),
  postForm: <T>(path: string, form: FormData) => request<T>('POST', path, form),
  putForm: <T>(path: string, form: FormData) => request<T>('PUT', path, form),
  /** A file as the raw body (e.g. a video), with its own content type. */
  putRaw: <T>(path: string, file: Blob) => request<T>('PUT', path, file),
  /** Uploads return their validation report with HTTP 422 when rows fail. */
  upload: <T>(path: string, file: File) => {
    const form = new FormData();
    form.append('file', file);
    return request<T>('POST', path, form, true);
  },
};

// Types mirror the OpenAPI schemas.

export type Role = 'LEADERSHIP' | 'BD_LEAD' | 'ACCOUNT_EXECUTIVE' | 'DELIVERY' | 'SOLUTIONS' | 'ADMIN';

export const ROLE_LABELS: Record<Role, string> = {
  LEADERSHIP: 'Leadership',
  BD_LEAD: 'BD lead',
  ACCOUNT_EXECUTIVE: 'Account executive',
  DELIVERY: 'Delivery and resourcing',
  SOLUTIONS: 'Solutions and pre-sales',
  ADMIN: 'Admin',
};

export interface Me {
  id: number;
  email: string;
  name: string;
  roles: Role[];
  canSeeRestricted: boolean;
  canImport: boolean;
}

export interface SignInInfo {
  url: string;
  allowedDomain: string;
  devLogin: boolean;
  preview: boolean;
}

export interface RowError {
  row: number;
  column?: string;
  value?: string;
  message: string;
}

export interface ImportReport {
  entityType: string;
  fileName: string;
  totalRows: number;
  valid: boolean;
  toCreate: number;
  toUpdate: number;
  committed: boolean;
  batchId?: number;
  errorCount: number;
  errors: RowError[];
}

export interface ImportBatch {
  id: number;
  entityType: string;
  fileName: string;
  status: 'FAILED' | 'COMMITTED';
  totalRows: number;
  createdCount: number;
  updatedCount: number;
  failedCount: number;
  uploadedBy: string;
  uploadedAt: string;
}

export interface Account {
  id: number;
  name: string;
  parentCompany: string;
  parentHqCountry?: string;
  city: string;
  websiteDomain: string;
  industry?: string;
  headcountBand?: string;
  yearEstablished?: number;
  techStack: string[];
  relationship: 'PROSPECT' | 'CLIENT' | 'PAST_CLIENT';
  ownerId: number;
  ownerName: string;
  source: string;
  notes?: string;
  activeEngineers: number;
  researchedAt: string | null;
  employeeCount?: number | null;
  openRoles?: number | null;
  openRolesAsOf?: string | null;
  openRolesSource?: string | null;
  fitScore?: number | null;
  fitReasons: string[];
}

export interface AccountFacets {
  cities: string[];
  industries: string[];
}

/** Size for display: the exact count when known, otherwise the band. */
export function accountSize(a: Pick<Account, 'employeeCount' | 'headcountBand'>): string {
  if (a.employeeCount !== null && a.employeeCount !== undefined) return a.employeeCount.toLocaleString('en-IN');
  return a.headcountBand ?? '—';
}

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
}

export interface Contact {
  id: number;
  accountId: number;
  accountName: string;
  fullName: string;
  title?: string;
  persona: string;
  linkedinUrl?: string;
  email?: string;
  phone?: string;
  city?: string;
  source: string;
  consentBasis: string;
  optedOut: boolean;
}

export interface Contract {
  id: number;
  contractRef: string;
  accountId: number;
  accountName: string;
  contractType: 'MSA' | 'SOW';
  parentMsaRef?: string;
  workType?: string;
  pricingModel?: string;
  totalValueInr?: number | null;
  startDate: string;
  endDate?: string;
  renewalDate?: string;
  status: string;
  clientPermissionToName: boolean;
}

export interface Engineer {
  id: number;
  employeeCode: string;
  fullName: string;
  workEmail?: string | null;
  primaryRole: string;
  seniority: string;
  skills: string[];
  location?: string;
  availability: string;
  availableFrom?: string;
  consentToShareProfile: boolean;
  currentAllocationPercent: number;
}

export interface Deployment {
  id: number;
  engineerId: number;
  engineerName: string;
  employeeCode: string;
  seniority: string;
  accountId: number;
  accountName: string;
  sowRef?: string;
  teamOrProject?: string;
  role: string;
  clientManagerName?: string;
  allocationPercent: number;
  billRateInr?: number | null;
  rateUnit?: 'MONTH' | 'DAY' | 'HOUR';
  startDate: string;
  expectedEndDate?: string;
  status: string;
}

export interface AccountDetail {
  account: Account;
  contacts: Contact[];
  contracts: Contract[];
  deployments: Deployment[];
  monthlyBillingInr?: number | null;
}

export interface UserView {
  id: number;
  email: string;
  name: string;
  active: boolean;
  roles: Role[];
  lastLoginAt?: string;
}

export type OpportunityType = 'STAFF_AUGMENTATION' | 'PROJECT';

export interface Requirement {
  id?: number;
  role: string;
  skills: string[];
  seniority: string;
  headcount: number;
  locationMode: 'ONSITE' | 'HYBRID' | 'REMOTE' | '';
  location?: string | null;
  startDate: string;
  durationMonths?: number | null;
  allocationPercent: number;
  rateInr?: number | null;
  rateUnit?: 'MONTH' | 'DAY' | 'HOUR' | '' | null;
  deploymentRequest?: string | null;
}

export interface StageChange {
  fromStage?: string | null;
  toStage: string;
  changedBy: string;
  changedAt: string;
}

export interface Opportunity {
  id: number;
  accountId: number;
  accountName: string;
  name: string;
  type: OpportunityType;
  ownerId: number;
  ownerName: string;
  stage: string;
  stageLabel: string;
  stageOutcome: 'OPEN' | 'WON' | 'LOST';
  valueInr?: number | null;
  probability: number;
  weightedValueInr?: number | null;
  expectedCloseDate?: string | null;
  decisionMakerContactId?: number | null;
  decisionMakerName?: string | null;
  needSummary?: string | null;
  targetStartDate?: string | null;
  lossReasonCode?: string | null;
  scopeSummary?: string | null;
  pricingModel?: string | null;
  estimateInr?: number | null;
  teamShape?: string | null;
  timeline?: string | null;
  version: number;
  updatedAt: string;
  requirements: Requirement[];
  history: StageChange[];
  /** Where the lead came from (ADR-0027). */
  leadSource?: LeadSource | null;
  leadSourceDetail?: string | null;
}

export type LeadSource = 'INBOUND' | 'REFERRAL' | 'LINKEDIN' | 'EVENT' | 'NETWORK' | 'PROSPECTING' | 'SEQUENCE' | 'PARTNER' | 'OTHER';

export const LEAD_SOURCE_LABELS: Record<LeadSource, string> = {
  INBOUND: 'Inbound (they contacted us)',
  REFERRAL: 'Referral',
  LINKEDIN: 'LinkedIn',
  EVENT: 'Event or conference',
  NETWORK: 'Our network (GTN)',
  PROSPECTING: 'Prospecting queue',
  SEQUENCE: 'Email sequence',
  PARTNER: 'Partner',
  OTHER: 'Other',
};

export interface Activity {
  id: number;
  accountId: number;
  accountName: string;
  contactId?: number | null;
  contactName?: string | null;
  userName: string;
  channel: string;
  occurredOn: string;
  summary: string;
  outcome: string;
  createdAt: string;
  conversationId?: number | null;
}

export type ConversationStatus = 'STARTED' | 'REPLIED' | 'MEETING_BOOKED' | 'OPPORTUNITY' | 'GONE_QUIET' | 'CLOSED';

export const CONVERSATION_STATUS_LABELS: Record<ConversationStatus, string> = {
  STARTED: 'Started',
  REPLIED: 'Replied',
  MEETING_BOOKED: 'Meeting booked',
  OPPORTUNITY: 'Opportunity',
  GONE_QUIET: 'Gone quiet',
  CLOSED: 'Closed',
};

export interface Conversation {
  id: number;
  accountId: number;
  accountName: string;
  city: string;
  websiteDomain: string;
  contactId?: number | null;
  personName: string;
  personTitle?: string | null;
  topic: string;
  ownerId: number;
  ownerName: string;
  status: ConversationStatus;
  nextStep?: string | null;
  nextStepDue?: string | null;
  opportunityId?: number | null;
  opportunityName?: string | null;
  lastTouchOn: string;
  lastSummary?: string | null;
  createdAt: string;
  version: number;
  eventId?: number | null;
  eventName?: string | null;
}

export interface ConversationDetail {
  conversation: Conversation;
  updates: Activity[];
}

export interface ConversationSummary {
  open: number;
  overdue: number;
  dueThisWeek: number;
  meetingsBooked: number;
  opportunities: number;
  goneQuiet: number;
  startedLast30Days: number;
}

export interface ConversationPage {
  items: Conversation[];
  summary: ConversationSummary;
}

export type Strength = 'CLOSE' | 'KNOW_WELL' | 'ACQUAINTANCE';
export const STRENGTH_LABELS: Record<Strength, string> = { CLOSE: 'Close', KNOW_WELL: 'Know well', ACQUAINTANCE: 'Acquaintance' };
export const ACCOUNT_LINK_LABELS: Record<string, string> = { WORKS_THERE: 'Works there', CAN_INTRODUCE: 'Can introduce us' };

export interface Knower { userId: number; userName: string; strength: Strength; howKnown?: string | null; connectedOn: string }

export interface Connection {
  id: number;
  fullName: string;
  currentCompany?: string | null;
  currentRole?: string | null;
  city?: string | null;
  linkedinUrl?: string | null;
  email?: string | null;
  accountId?: number | null;
  accountName?: string | null;
  accountLink?: 'WORKS_THERE' | 'CAN_INTRODUCE' | null;
  contactId?: number | null;
  notes?: string | null;
  knownBy: Knower[];
  firstConnectedOn?: string | null;
  createdAt: string;
  version: number;
  metAtEventId?: number | null;
  metAtEventName?: string | null;
  /** Set when the connection has a photo; changes whenever it does (ADR-0014). */
  photoVersion?: number | null;
  /** Digits with the country code, for WhatsApp click-to-chat (GTN). */
  whatsapp?: string | null;
  /** Where they come from, e.g. "college alumni" (GTN). */
  sourceTag?: string | null;
}

// ---- GTN, Go To Network (ADR-0017, ADR-0018) ----

export type GtnStage = 'INITIATE' | 'RESPONDED' | 'UNRESPONSIVE' | 'INTRO_MADE' | 'CALL_SCHEDULED' | 'WARM_COMMITMENT' | 'MONTHLY_BEEP';
export const GTN_STAGES: GtnStage[] = ['INITIATE', 'RESPONDED', 'UNRESPONSIVE', 'INTRO_MADE', 'CALL_SCHEDULED', 'WARM_COMMITMENT', 'MONTHLY_BEEP'];
export const GTN_STAGE_LABELS: Record<GtnStage, string> = {
  INITIATE: 'Initiate', RESPONDED: 'Responded', UNRESPONSIVE: 'Unresponsive', INTRO_MADE: 'Intro made',
  CALL_SCHEDULED: 'Call scheduled', WARM_COMMITMENT: 'Warm commitment', MONTHLY_BEEP: 'Monthly beep',
};
export type WhyReason = 'NOT_SEEN' | 'INERTIA' | 'NOT_RIGHT_TIME';
export const WHY_LABELS: Record<WhyReason, string> = {
  NOT_SEEN: 'Not seen on LinkedIn', INERTIA: 'Inertia to respond', NOT_RIGHT_TIME: 'Now is not the right time',
};
export const WHY_HINTS: Record<WhyReason, string> = {
  NOT_SEEN: 'Probably never read it: they are rarely on LinkedIn. Send a friendly no-ask note by email or WhatsApp pointing back to it.',
  INERTIA: 'Seen, no reply. Make replying easy: a short, direct, specific ask. Be shameless.',
  NOT_RIGHT_TIME: 'Don\'t push. Park them with a revisit date; the monthly beep picks it up.',
};
export type GtnChannel = 'LINKEDIN' | 'EMAIL' | 'WHATSAPP' | 'CALL' | 'MEETING' | 'OTHER';
export const GTN_CHANNEL_LABELS: Record<GtnChannel, string> = {
  LINKEDIN: 'LinkedIn', EMAIL: 'Email', WHATSAPP: 'WhatsApp', CALL: 'Call', MEETING: 'Meeting', OTHER: 'Other',
};
export type CommitmentKind = 'REFERRAL' | 'INTRO_ONWARD' | 'PILOT_TALK' | 'FOLLOW_UP' | 'KEEP_POSTED';
export const COMMITMENT_LABELS: Record<CommitmentKind, string> = {
  REFERRAL: 'A referral', INTRO_ONWARD: 'An intro onward', PILOT_TALK: 'A pilot conversation', FOLLOW_UP: 'A follow-up',
  KEEP_POSTED: 'Keep me posted',
};

export interface GtnTrack {
  id: number;
  connectionId: number;
  fullName: string;
  company?: string | null;
  role?: string | null;
  linkedinUrl?: string | null;
  email?: string | null;
  whatsapp?: string | null;
  sourceTag?: string | null;
  photoVersion?: number | null;
  ownerId: number;
  ownerName: string;
  stage: GtnStage;
  stageSince: string;
  daysInStage: number;
  whyReason?: WhyReason | null;
  nextAction: string;
  nextActionOn: string;
  overdue: boolean;
  lastOutOn?: string | null;
  lastInOn?: string | null;
  lastChannel?: GtnChannel | null;
  nudgesSent: number;
  revisitReason?: string | null;
  beepIntervalDays: number;
  callOn?: string | null;
  howWeKnow?: string | null;
  lastTopic?: string | null;
  version: number;
  /** Their profile page was opened and the direct ask is due (ADR-0019). */
  askNow: boolean;
  visitedAt?: string | null;
  bestVideoPct: number;
  interestedAt?: string | null;
  /** A reply found in Gmail waits for the owner to say what it meant (ADR-0020). */
  replyCheck: boolean;
  /** The booked call's time, when booked on the calendar. */
  callAt?: string | null;
}

export interface GtnSuggestion {
  templateId?: number | null;
  templateName?: string | null;
  channel: 'LINKEDIN' | 'EMAIL' | 'WHATSAPP';
  subject?: string | null;
  body: string;
}

export type GtnTask = 'REPLY_CHECK' | 'ASK_NOW' | 'CHECK' | 'DIAGNOSE' | 'NUDGE' | 'INTRO' | 'BOOK_CALL' | 'CALL_REMINDER' | 'CALL_OUTCOME' | 'BEEP';

export interface GtnNext {
  track: GtnTrack;
  task: GtnTask;
  taskLabel: string;
  overdueDays: number;
  suggestedReason?: WhyReason | null;
  suggestion?: GtnSuggestion | null;
}

export interface GtnCounts {
  byStage: Record<GtnStage, number>;
  total: number;
  due: number;
  overdue: number;
}

export interface GtnRules {
  unresponsiveDays: number;
  nudgeSpacingDays: number;
  nudgeCap: number;
  beepIntervalDays: number;
}

export interface GtnTouch {
  id: number;
  channel: GtnChannel;
  direction: 'OUT' | 'IN';
  kind: string;
  summary: string;
  occurredOn: string;
  userName: string;
  templateId?: number | null;
  createdAt: string;
}

export interface GtnStageChange {
  id: number;
  fromStage?: GtnStage | null;
  toStage: GtnStage;
  changedBy: string;
  changedAt: string;
  note?: string | null;
}

export interface GtnCommitment {
  id: number;
  kind: CommitmentKind;
  description: string;
  recordedBy: string;
  recordedAt: string;
}

export interface GtnTrackPage {
  detail: { track: GtnTrack; touches: GtnTouch[]; changes: GtnStageChange[]; commitments: GtnCommitment[] };
  next: GtnNext;
  rules: GtnRules;
}

export interface GtnToday {
  items: GtnNext[];
  counts: GtnCounts;
  rules: GtnRules;
}

export interface GtnBoard {
  tracks: GtnTrack[];
  counts: GtnCounts;
  rules: GtnRules;
}

export interface GtnTemplate {
  id: number;
  name: string;
  stage: GtnStage;
  reason?: WhyReason | null;
  channel: 'ANY' | 'LINKEDIN' | 'EMAIL' | 'WHATSAPP';
  subject?: string | null;
  body: string;
  active: boolean;
  version: number;
}

export interface ProfilePage {
  id: number;
  ownerId: number;
  ownerName: string;
  headline: string;
  intro?: string | null;
  proofPoints: string[];
  bookingUrl?: string | null;
  whatsapp?: string | null;
  interestedEnabled: boolean;
  videoType?: string | null;
  videoBytes?: number | null;
  videoUpdatedAt?: string | null;
  hasCaptions: boolean;
  version: number;
  bookingMode: 'LINK' | 'CALENDAR';
  slotMinutes: number;
  dayStart: string;
  dayEnd: string;
}

/** My Google connection for GTN (ADR-0020). */
export interface GoogleStatus {
  available: boolean;
  connected: boolean;
  email?: string | null;
  canSend: boolean;
  canRead: boolean;
  canCalendar: boolean;
  connectedAt?: string | null;
  problem?: string | null;
}

export interface ProfileStats {
  url?: string | null;
  visits: number;
  lastVisitAt?: string | null;
  bestVideoPct: number;
  ctaClicks: number;
  interestedAt?: string | null;
  events: { kind: string; value?: string | null; occurredAt: string }[];
}

export interface GtnDashboard {
  from: string;
  to: string;
  byStage: Record<GtnStage, number>;
  total: number;
  cohort: { started: number; responded: number; intro: number; call: number; warm: number };
  commitments: number;
  reasons: { reason: WhyReason; total: number; replied: number; parked: number; stillQuiet: number; nudges: number }[];
  nudges: number;
  nudgedThenReplied: number;
  beepsSent: number;
  overdue: number;
  missedBeeps: number;
  profile: { links: number; visitors: number; watched75: number; ctaClicks: number; interested: number };
  sources: { source: string; started: number; responded: number; warm: number }[];
  beepsOnTime: number;
  team: GtnTeamRow[];
}

/** One owner's GTN (ADR-0021). */
export interface GtnTeamRow {
  userId: number;
  name: string;
  active: boolean;
  onGtn: number;
  due: number;
  overdue: number;
  started: number;
  responded: number;
  warm: number;
  commitments: number;
  beepsSent: number;
  beepsOnTime: number;
}

export interface HandOverResult {
  handedOver: number;
  toName?: string | null;
  skipped: string[];
}

export interface PersonOption {
  id: number;
  name: string;
}

export interface ImportResult {
  rows: number;
  added: number;
  linked: number;
  alreadyKnown: number;
  skipped: number;
  problems: { row: number; message: string }[];
  sample: string[];
  dryRun: boolean;
}

export type EventKind = 'CONFERENCE' | 'MEETUP' | 'WEBINAR' | 'ROUNDTABLE' | 'OTHER';
export type EventRole = 'WATCHING' | 'SIGNED_UP' | 'ATTENDING' | 'PRESENTING' | 'STALL' | 'ORGANISING';
export const EVENT_KIND_LABELS: Record<EventKind, string> = {
  CONFERENCE: 'Conference', MEETUP: 'Meetup', WEBINAR: 'Webinar', ROUNDTABLE: 'Roundtable', OTHER: 'Other',
};
export const EVENT_ROLE_LABELS: Record<EventRole, string> = {
  WATCHING: 'Watching', SIGNED_UP: 'Signed up', ATTENDING: 'Attending', PRESENTING: 'Presenting', STALL: 'Stall',
  ORGANISING: 'Organising',
};

export interface BdEvent {
  id: number;
  name: string;
  kind: EventKind;
  startsOn: string;
  endsOn?: string | null;
  city?: string | null;
  online: boolean;
  url?: string | null;
  organiser?: string | null;
  ourRole: EventRole;
  notes?: string | null;
  outcome?: string | null;
  attendees: { userId: number; name: string }[];
  conversations: number;
  connections: number;
  version: number;
}

export interface BdEventDetail { event: BdEvent; conversations: Conversation[]; connections: Connection[] }

export interface BdEventPage {
  items: BdEvent[];
  summary: { next30Days: number; presentingOrOrganising: number; thisQuarter: number; peopleMetLast90Days: number };
}

export interface ConnectionPage {
  items: Connection[];
  summary: { total: number; knownByMe: number; linkedToAccounts: number; addedLast30Days: number; weekly: { weekStart: string; added: number }[] };
}

export interface Stage {
  code: string;
  label: string;
  defaultProbability: number;
  outcome: 'OPEN' | 'WON' | 'LOST';
}

export interface ReferenceData {
  stages: Stage[];
  seniorityRules: { seniority: string; maxConcurrentClients: number }[];
  picklists: Record<string, { code: string; label: string }[]>;
}

/** Roles that may change the pipeline and log activities. */
/** May work any GTN contact, hand contacts over and see the team (ADR-0021); everyone else works their own. */
export function canManageNetwork(me: Me): boolean {
  return me.roles.some((r) => ['LEADERSHIP', 'BD_LEAD', 'ADMIN'].includes(r));
}

/** The owner, or a manager, works a GTN contact (ADR-0021). */
export function canWorkTrack(me: Me, ownerId: number): boolean {
  return canEditPipeline(me) && (ownerId === me.id || canManageNetwork(me));
}

export function canEditPipeline(me: Me): boolean {
  return me.roles.some((r) => ['LEADERSHIP', 'BD_LEAD', 'ACCOUNT_EXECUTIVE', 'SOLUTIONS', 'ADMIN'].includes(r));
}

export const CHANNEL_LABELS: Record<string, string> = {
  LINKEDIN_CONNECTION: 'LinkedIn connection request',
  LINKEDIN_MESSAGE: 'LinkedIn message',
  INMAIL: 'InMail',
  EMAIL: 'Email',
  CALL: 'Call',
  MEETING: 'Meeting',
  EVENT: 'Event',
  REFERRAL: 'Referral',
};

export const OUTCOME_LABELS: Record<string, string> = {
  NO_REPLY: 'No reply yet',
  REPLIED: 'Replied',
  MEETING_BOOKED: 'Meeting booked',
  NOT_INTERESTED: 'Not interested',
  REFERRED_ON: 'Referred to someone else',
  DONE: 'Done',
};

export interface ProfileSuggestion {
  fullName: string;
  title: string;
  company: string;
  city: string;
  persona: string;
  personaReason: string;
  notes: string;
}

export interface ResearchFact { statement: string; source: string }

export interface AccountResearch {
  id: number;
  accountId: number;
  status: 'RUNNING' | 'DONE' | 'FAILED';
  summary?: {
    centreOverview: string;
    facts: ResearchFact[];
    buyingSignals: ResearchFact[];
    likelyNeeds: string[];
    recommendedOffers: { offer: string; why: string }[];
    whoToContact: { persona: string; why: string; knownContact?: string | null }[];
    openingMessage: string;
    talkingPoints: string[];
    cautions: string[];
    fitRating?: 'STRONG' | 'MEDIUM' | 'WEAK' | null;
  } | null;
  sources: { url: string; title: string }[];
  error?: string | null;
  model?: string | null;
  requestedBy: string;
  requestedAt: string;
  finishedAt?: string | null;
  laterFailure?: string | null;
}

export interface GccCandidate {
  candidate: {
    company: string; parentCompany: string; hqCountry: string; city: string; websiteDomain: string;
    industry: string; description: string; source: string;
  };
  domain: string;
  validDomain: boolean;
  alreadyInApp: boolean;
}

export interface GccSearch {
  id: number;
  city: string;
  industry?: string | null;
  status: 'RUNNING' | 'DONE' | 'FAILED';
  candidates: GccCandidate[];
  error?: string | null;
  requestedBy: string;
  requestedAt: string;
  finishedAt?: string | null;
}

/** What the BD assistant understood from a pasted note or screenshots (ADR-0013). */
export interface AssistantReading {
  reply: string;
  fullName: string;
  title: string;
  company: string;
  city: string;
  linkedinUrl: string;
  topic: string;
  channel: string;
  occurredOn: string;
  summary: string;
  outcome: string;
  nextStep: string;
  nextStepDue: string;
  newConnection: boolean;
  /** Where their profile photo is: screenshot index and a box as fractions of that screenshot. */
  photo?: PhotoBox | null;
  /** TOUCH (a person), EVENT (a conference or meetup) or INTERVIEW (a leader interview). */
  about?: 'TOUCH' | 'EVENT' | 'INTERVIEW' | 'ACCOUNT' | 'OPPORTUNITY';
  event?: AssistantEvent | null;
  interview?: AssistantInterview | null;
  account?: AssistantAccount | null;
  opportunity?: AssistantOpportunity | null;
}

export interface AssistantAccount {
  name: string; parentCompany: string; parentHqCountry: string; city: string; websiteDomain: string; industry: string;
  yearEstablished?: number | null; employeeCount?: number | null; openRoles?: number | null; notes: string;
}

export interface AssistantOpportunity {
  name: string; type: OpportunityType; valueInr?: number | null; expectedCloseDate: string; needSummary: string;
  targetStartDate: string; stage: string;
}

export interface AssistantEvent {
  name: string; kind: EventKind; startsOn: string; endsOn: string; city: string; online: boolean; url: string;
  organiser: string; ourRole: EventRole; notes: string;
}

export interface AssistantInterview {
  leaderName: string; leaderTitle: string; company: string; topic: string; format: string; status: string; on: string;
  publishedUrl: string; notes: string;
}

export interface InterviewMatch {
  id: number; leaderName: string; leaderTitle?: string | null; company?: string | null; topic: string; format: string;
  status: string; scheduledOn?: string | null; version: number;
}

export interface PhotoBox { image: number; x: number; y: number; width: number; height: number }

export interface FoundAccount { id: number; name: string; parentCompany: string; city: string; websiteDomain: string }

export type AssistantSuggestion = 'UPDATE_CONVERSATION' | 'START_CONVERSATION' | 'ADD_CONNECTION' | 'EVENT' | 'INTERVIEW'
  | 'ACCOUNT' | 'OPPORTUNITY';

export interface AssistantAnswer {
  reading: AssistantReading;
  conversations: Conversation[];
  connections: Connection[];
  accounts: FoundAccount[];
  contactId?: number | null;
  events?: BdEvent[];
  interviews?: InterviewMatch[];
  opportunities?: Opportunity[];
  suggestion: AssistantSuggestion;
}

/** Walnut, the BD agent (ADR-0015). */
export interface WalnutAction {
  type: 'OPEN' | 'DRAFT' | 'SET_NEXT_STEP' | 'LOG_UPDATE';
  label: string;
  path: string;
  text: string;
  conversationId?: number | null;
  nextStep: string;
  nextStepDue: string;
  channel: string;
  summary: string;
  outcome: string;
}

export interface WalnutMessage {
  id: number;
  author: 'PERSON' | 'WALNUT';
  kind: 'CHAT' | 'BRIEF' | 'REVIEW';
  body: string;
  actions: WalnutAction[];
  createdAt: string;
}

export interface WalnutStatus { available: boolean; chatEnabled: boolean; emailEnabled: boolean; worksWith: string[] }

export interface WalnutSettings { emailBrief: boolean; emailAvailable: boolean; email: string }

/** Realising opportunities (ADR-0016). */
export type CandidateStatus = 'PROPOSED' | 'SHARED' | 'INTERVIEW' | 'SELECTED' | 'ONBOARDING' | 'STARTED' | 'REJECTED' | 'WITHDRAWN';

export const CANDIDATE_STATUS_LABELS: Record<CandidateStatus, string> = {
  PROPOSED: 'Proposed', SHARED: 'Profile shared', INTERVIEW: 'Client interview', SELECTED: 'Selected',
  ONBOARDING: 'Onboarding', STARTED: 'Started', REJECTED: 'Rejected', WITHDRAWN: 'Withdrawn',
};

export const CANDIDATE_FLOW: CandidateStatus[] = ['PROPOSED', 'SHARED', 'INTERVIEW', 'SELECTED', 'ONBOARDING', 'STARTED'];

export interface Candidate {
  id: number;
  requirementId: number;
  engineerId?: number | null;
  name: string;
  source: string;
  seniority?: string | null;
  availability?: string | null;
  consent?: boolean | null;
  status: CandidateStatus;
  statusOn?: string | null;
  interviewOn?: string | null;
  startOn?: string | null;
  notes?: string | null;
  proposedBy?: string | null;
  createdAt: string;
  version: number;
}

export interface RequirementStatus {
  requirementId: number;
  opportunityId: number;
  opportunityName: string;
  accountId: number;
  accountName: string;
  stage: string;
  stageOutcome: 'OPEN' | 'WON' | 'LOST';
  ownerId: number;
  ownerName: string;
  role: string;
  seniority: string;
  skills: string[];
  headcount: number;
  startDate: string;
  receivedOn?: string | null;
  byStatus: Partial<Record<CandidateStatus, number>>;
  active: number;
  selected: number;
  started: number;
  deploymentRequest?: string | null;
}

/** Roles that may propose and move candidates: BD and Delivery. */
export function canEditFulfilment(me: Me): boolean {
  return me.roles.some((r) => ['LEADERSHIP', 'BD_LEAD', 'ACCOUNT_EXECUTIVE', 'SOLUTIONS', 'DELIVERY', 'ADMIN'].includes(r));
}
