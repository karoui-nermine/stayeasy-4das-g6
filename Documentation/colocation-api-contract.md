# Colocation API and access contract

**Status:** API and access contract for the current backend implementation. The frontend and end-to-end flows still need to be brought into line and verified.

This contract turns the colocation features in the StayEasy presentation into backend and frontend behavior. It keeps the `/api/v1` namespace and uses the authenticated Keycloak subject as the user's identity.

## Roles and identity

| Actor | Allowed actions |
|---|---|
| `VOYAGEUR_ETUDIANT` | Browse open stays; create and organize a group stay; request to join; participate in accepted groups; register for activities; vote; leave feedback after a completed stay. |
| `PROPRIETAIRE` | Publish and organize a shared-stay announcement only for an accommodation they own; review requests and manage that stay. Ownership must be verified with Accommodation. Owners do not use traveler-only participation or review actions in v1. |
| `EQUIPE_TECHNIQUE` | No colocation actions. |

All routes require a valid Keycloak access token, except health and API documentation routes. The Gateway authenticates the token; the Colocation service enforces the role and the resource-level rules below. The Colocation service must not be reachable directly from outside the trusted application network.

Never accept `creatorId`, `userId`, or voter/reviewer IDs from request bodies. Derive the acting user from the token subject (`sub`). A stay's organizer is the subject that created it.

## Shared stays

### Routes

| Method and path | Access | Behavior |
|---|---|---|
| `GET /api/v1/shared-stays` | Authenticated traveler or owner | List upcoming open stays organized by other users; supports `experienceType`, `dateFrom`, `dateTo`, `page`, and `size`. |
| `GET /api/v1/shared-stays/mine` | Stay creator | List the current user's stays, including closed and completed stays. |
| `GET /api/v1/shared-stays/participating` | Traveler | List stays where the current user has an accepted membership, excluding stays they organize. |
| `POST /api/v1/shared-stays` | Authenticated traveler, or owner for an owned accommodation | Create a stay; organizer is set from the token. Returns `201`. |
| `GET /api/v1/shared-stays/{stayId}` | Authenticated user | Get stay details. |
| `PUT /api/v1/shared-stays/{stayId}` | Organizer | Edit the stay while it is `OPEN` and before its start date. |
| `PATCH /api/v1/shared-stays/{stayId}/status` | Organizer | Close or cancel the stay. |
| `GET /api/v1/shared-stays/{stayId}/members` | Organizer or accepted member | List accepted participants. |
| `POST /api/v1/shared-stays/{stayId}/join-requests` | Authenticated traveler | Submit a request to join. Returns `201` with `PENDING` status. |
| `GET /api/v1/shared-stays/{stayId}/join-requests?status=PENDING` | Organizer | Review requests for the organizer's stay. |
| `PATCH /api/v1/join-requests/{requestId}` | Organizer of the request's stay | Approve or reject a pending request. |
| `DELETE /api/v1/join-requests/{requestId}` | Request author | Cancel their pending request. A cancelled request can be resubmitted; a rejected one cannot in v1. |
| `GET /api/v1/join-requests/mine` | Traveler | List the current user's pending requests so the UI can restore their state after refresh. |
| `DELETE /api/v1/shared-stays/{stayId}/membership` | Accepted member | Leave the group. Organizer cannot leave; they must close or cancel the stay. |

The existing immediate `POST /shared-stays/{id}/join` behavior is replaced by the request-and-approval flow so a caller cannot bypass organizer approval.

### Create request

```json
{
  "title": "Nature Escape",
  "description": "A quiet weekend near the coast.",
  "startDate": "2026-12-15",
  "endDate": "2026-12-20",
  "maxParticipants": 5,
  "experienceType": "NATURE",
  "accommodationId": 12
}
```

`title`, dates, capacity, experience type, and accommodation are required. Capacity includes the organizer. Accommodation must confirm the accommodation exists and is active; for an owner, it must also confirm ownership. The requested group size cannot exceed the accommodation's `maxCapacity`. Dates must be valid, start today or later, and end on or after the start.

### Join request decision

```json
{ "decision": "APPROVE" }
```

`decision` is `APPROVE` or `REJECT`. A user may have at most one request record per stay. Approval is atomic: it fails with `409` if the stay is no longer open or has reached capacity. A requester cannot approve their own request. Rejected requests cannot be resubmitted in v1; cancelled requests can be reopened by resubmitting.

### Stay and request states

- Stay: `OPEN`, `FULL`, `CLOSED`, `CANCELLED`, `COMPLETED`.
- Join request: `PENDING`, `APPROVED`, `REJECTED`, `CANCELLED`.
- Capacity changes `OPEN` to `FULL`; when an accepted member leaves, `FULL` may return to `OPEN` if the stay has not started and is not otherwise closed.
- `CLOSED` and `CANCELLED` are organizer actions. `COMPLETED` is derived once the end date has passed. Terminal states cannot be reopened in v1.

## Activities and sign-ups

| Method and path | Access | Behavior |
|---|---|---|
| `GET /api/v1/activities?sharedStayId={stayId}` | Organizer or accepted member | List a group's activities. |
| `POST /api/v1/activities` | Organizer | Create an activity for an `OPEN` stay. |
| `PUT /api/v1/activities/{activityId}` | Organizer | Edit an activity before it starts. |
| `DELETE /api/v1/activities/{activityId}` | Organizer | Cancel an activity. |
| `GET /api/v1/activities/{activityId}/participants` | Organizer or accepted member | List registered members. |
| `POST /api/v1/activities/{activityId}/participants` | Accepted member | Register the current user once. |
| `DELETE /api/v1/activities/{activityId}/participants/me` | Registered member | Cancel their registration before the activity starts. |

Activity title and date are required; date must be inside the stay dates. Only accepted stay members can register. Duplicate registration returns `409`.

## Group votes

| Method and path | Access | Behavior |
|---|---|---|
| `GET /api/v1/votes?sharedStayId={stayId}` | Organizer or accepted member | List group votes. |
| `POST /api/v1/votes` | Organizer | Create a vote with at least two options and a deadline. |
| `GET /api/v1/votes/{voteId}` | Organizer or accepted member | Get the vote and its options. |
| `PUT /api/v1/votes/{voteId}` | Organizer | Edit while open and before the deadline. |
| `DELETE /api/v1/votes/{voteId}` | Organizer | Cancel a vote. |
| `PATCH /api/v1/votes/{voteId}/status` | Organizer | Close or cancel a vote before its deadline. |
| `PUT /api/v1/votes/{voteId}/ballot` | Accepted member | Cast or change the current user's single ballot before the deadline. |
| `GET /api/v1/votes/{voteId}/results` | Organizer or accepted member | Get totals after the deadline or after the organizer closes the vote. |

Options are structured `{ "id", "label" }` values, not a comma-separated string. A vote is `OPEN`, `CLOSED`, or `CANCELLED`. The service records the authenticated user as voter and prevents duplicate ballots.

## Matching

`POST /api/v1/matching/calculate` is available to an authenticated traveler. It accepts a stay ID, preferred experience types, and an optional maximum nightly budget. The response includes a score from 0 to 100 and human-readable match reasons. The service verifies the stay and obtains its accommodation price from Accommodation. No user ID is accepted in the body.

```json
{
  "sharedStayId": 101,
  "preferences": ["NATURE", "BIEN_ETRE"],
  "budgetMax": 150
}
```

```json
{
  "sharedStayId": 101,
  "score": 85,
  "reasons": ["Experience matches your preference", "Within your nightly budget"]
}
```

The scoring weights are deterministic and use only supplied criteria. When both are supplied, experience match contributes 60 points and budget contributes up to 40 points. Budget fit is proportional to the shared nightly accommodation price divided by the group's maximum capacity, capped at 100%. If only one criterion is supplied, its score is normalized to 0–100 so an omitted criterion does not count as a mismatch. A request with neither preferences nor budget returns `400`.

## Feedback

| Method and path | Access | Behavior |
|---|---|---|
| `GET /api/v1/feedback?sharedStayId={stayId}` | Organizer or accepted member | List feedback for the stay. |
| `POST /api/v1/feedback` | Accepted member, after completion | Create one review for the current user and stay. |
| `PUT /api/v1/feedback/{feedbackId}` | Review author | Edit their review. |
| `DELETE /api/v1/feedback/{feedbackId}` | Review author | Delete their review. |

Rating is an integer from 1 to 5. Comment is optional and length-limited. A user can submit at most one review per stay, and cannot review before the stay is completed.

## Shared response and error rules

Stay listing responses wrap `items` with `page`, `size`, `totalElements`, and `totalPages`. Stay items include `id`, `title`, `description`, `startDate`, `endDate`, `maxParticipants`, `currentParticipants`, `experienceType`, `status`, `accommodationId`, and `creatorId`. Member and pending-request responses include `firstName`, `lastName`, and `displayName` when User service can resolve the profile; `displayName` falls back to the user ID if profile lookup is unavailable. Member responses include role and membership status; pending join requests are returned separately and never counted as participants.

Use consistent HTTP results: `200` read/update, `201` create, `204` delete, `400` invalid input, `401` missing/invalid token, `403` wrong role or not allowed for this resource, `404` missing resource, `409` state/capacity/duplicate conflict, `502` invalid downstream response, and `503` unavailable dependency. Error body follows the existing `{ timestamp, status, error, message }` shape.

Enforce uniqueness and capacity in the database/transaction layer as well as in service logic: one active join request per user/stay, one accepted membership per user/stay, one registration per user/activity, one ballot per user/vote, and one review per user/stay.

## Out of scope for this contract

RabbitMQ event names and payload schemas are defined after these API actions are implemented. UI layout and visual design are defined separately; the frontend must use these route and payload contracts rather than inventing user IDs or simulating successful writes.
