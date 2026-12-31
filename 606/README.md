# #606: spoken numbers in digits

Emulator, API 35, 2026-12-31. Before = develop 467da754, after = the branch. Synthesized voice.
Clips from the internal test voices are left out: 3 dictations, none with a number to convert.

| Build | Model and language | Said | Engine text | Result | Log |
| --- | --- | --- | --- | --- | --- |
| before | Tiny, fr | Nous avons compté mille soixante-cinq personnes dans la salle ce matin. | Nous m'a beaucoup aimé le soit sort de faire que personne n'a pas besoin de la faite sur ma terre. | Nous m'a beaucoup aimé le soit sort de faire que personne n'a pas besoin de la faite sur ma terre. | none (no such pass) |
| before | Tiny, fr | Le sac pèse trois virgule cinq kilos et il coûte vingt-trois euros. | Le sac pence, la miveau, la qu'il en aille, qu'il t'aute, ma t'aouanne haure. | Le sac pence, la miveau, la qu'il en aille, qu'il t'aute, ma t'aouanne haure. | none (no such pass) |
| before | Tiny, fr | Le rendez-vous est à quatorze heures trente, le sept décembre. | Le rendez-vous n'est pas cacton non, non, le fait n'est pas me. | Le rendez-vous n'est pas cacton non, non, le fait n'est pas me. | none (no such pass) |
| before | Tiny, fr | Pour la fête, elle est sur son trente et un. | pour la fère, elle est sous son pâle. | pour la fère, elle est sous son pâle. | none (no such pass) |
| before | Tiny, fr | Il y a quinze chaises et vingt personnes dans la salle. | Il y a con chème et m'a fait son dollar. | Il y a con chème et m'a fait son dollar. | none (no such pass) |
| before | Tiny, en | We counted one thousand sixty five people in the room this morning. | We counted 1,065 people in the room this morning. | We counted 1,065 people in the room this morning. | none (no such pass) |
| before | Tiny, en | The bag costs five dollars and we have fifteen tickets. | The man costs $5 and we have 15 tickets. | The man costs $5 and we have 15 tickets. | none (no such pass) |
| before | Tiny, en | The meeting is on December seven at two thirty in the afternoon. | The meeting in on December 7th to 30 in the afternoon. | The meeting in on December 7th to 30 in the afternoon. | none (no such pass) |
| before | Tiny, en | There are three hundred chairs and twenty people in the room. | There are three hundred chairs and twenty people in the room. | There are three hundred chairs and twenty people in the room. | none (no such pass) |
| after | Small Q5, fr | Nous avons compté mille soixante-cinq personnes dans la salle ce matin. | Nous avons coupé 165 personnes dans la salle semata. | Nous avons coupé 165 personnes dans la salle semata. | SpokenNumbers: action=unchanged lang=fr chars=53->53 |
| after | Small Q5, en | We counted one thousand sixty five people in the room this morning. | We counted 1065 people in the room this morning. | We counted 1065 people in the room this morning. | SpokenNumbers: action=unchanged lang=en chars=49->49 |
| after | Tiny, en | There are three hundred chairs and twenty people in the room. | There are three hundred chairs and twenty people in the room. | There are 300 chairs and 20 people in the room. | SpokenNumbers: action=converted lang=en chars=62->48 |
| after | Small Q5, fr | Bonjour, ma fille a trois ans et mon fils a cinq ans. | Bonjour, ma fille a tout à l'heure des mofies à sacre. | Bonjour, ma fille a tout à l'heure des mofies à sacre. | SpokenNumbers: action=unchanged lang=fr chars=55->55 |
| after | Small Q5, fr | Bonjour, elle habite à Paris depuis dix ans. | Bonjour, elle a dit appareil depuis 10 ans. | Bonjour, elle a dit appareil depuis 10 ans. | SpokenNumbers: action=unchanged lang=fr chars=44->44 |
| after | Small Q5, fr | Bonjour, le voyage dure deux heures et nous sommes trois. | Bonjour, le voyage du Béphar et nous sommes au Haua. | Bonjour, le voyage du Béphar et nous sommes au Haua. | SpokenNumbers: action=unchanged lang=fr chars=53->53 |
| after | Tiny, fr | There are three hundred chairs and twenty people in the room. | Les rires 300 chers et 20 bibles dans le rume. | Les rires 300 chers et 20 bibles dans le rume. | SpokenNumbers: action=unchanged lang=fr chars=47->47 |
| after | Tiny, fr | We counted one thousand sixty five people in the room this morning. | Nous comptes 1,665 people dans le monde, ce morning. | Nous comptes 1,665 people dans le monde, ce morning. | SpokenNumbers: action=unchanged lang=fr chars=53->53 |
| after | Tiny, fr | The bag costs five dollars and we have fifteen tickets. | Le man caste 5 dollars, et nous avons 15 tickets. | Le man caste 5 dollars, et nous avons 15 tickets. | SpokenNumbers: action=unchanged lang=fr chars=50->50 |

`before-en.png`: the English result before. The one after was overwritten by a later run; its text above was read from the screen.

`bench.txt`: time of the pass on the emulator's Android runtime, run by `NumbersBench.java`.
