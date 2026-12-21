import 'package:framenote_servicio_asistente/logic.dart';
import 'package:framenote_servicio_asistente/storage.dart';

void _expect(bool cond, String msg) {
  if (!cond) throw StateError('FALLO: $msg');
}

void main() {
  final ranked = scoreProjectsForRecommendation(
    [
      {'id': 'p-urgente', 'name': 'Comercial', 'status': 'IN_REVIEW', 'overdue': true},
      {'id': 'p-normal', 'name': 'Tutorial', 'status': 'EDITING', 'overdue': false},
    ],
    {
      'p-urgente': {
        'open': 3,
        'inProgress': 1,
        'videos': [
          {'videoId': 'v1', 'videoTitle': 'Spot', 'versionId': 'ver-99', 'version': 2}
        ],
      },
      'p-normal': {'open': 0, 'inProgress': 0, 'videos': []},
    },
  );
  _expect(ranked.length == 2 && ranked[0]['projectId'] == 'p-urgente', 'priorización incorrecta');
  _expect(ranked[0]['priorityLevel'] == 'ALTA', 'priorityLevel debe ser ALTA');

  final analysis = buildHeuristicVideoAnalysis(
    {'videoTitle': 'Spot 30s', 'version': 2, 'durationMs': 30000, 'originalFormat': 'MOV'},
    [
      {'timestampMs': 8000, 'authorName': 'Ana', 'text': 'Subir audio', 'status': 'PENDING'}
    ],
    projectName: 'Comercial',
  );
  _expect((analysis['suggestedTitles'] as List).length == 3, 'debe generar 3 títulos');
  _expect(analysis['readyForRelease'] == false, 'no debe estar listo con notas abiertas');

  final store = AssistantHistoryStore(':memory:');
  store.save('u-1', 'VIDEO_VERSION', 'ver-99', 'heuristic-local', analysis);
  _expect(store.listByAccount('u-1').length == 1, 'debe persistir en SQLite');

  print('OK: 3 pruebas unitarias Dart 3 en servicio-asistente superadas');
}
