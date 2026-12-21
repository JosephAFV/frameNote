import 'dart:convert';
import 'dart:io';
import 'package:http/http.dart' as http;
import 'package:shelf/shelf.dart';
import 'package:shelf/shelf_io.dart' as io;
import 'package:shelf_router/shelf_router.dart';

import 'package:framenote_servicio_asistente/logic.dart';
import 'package:framenote_servicio_asistente/storage.dart';

final _env = Platform.environment;
final _internalToken = _env['INTERNAL_TOKEN'] ?? 'dev-only-internal-token-0123456789';
final _espaciosUrl = (_env['ESPACIOS_URL'] ?? 'http://servicio-espacios:8082').replaceAll(RegExp(r'/+$'), '');
final _videosUrl = (_env['VIDEOS_URL'] ?? 'http://servicio-videos:8083').replaceAll(RegExp(r'/+$'), '');
final _revisionesUrl = (_env['REVISIONES_URL'] ?? 'http://servicio-revisiones:8084').replaceAll(RegExp(r'/+$'), '');

Response _json(Object body, {int status = 200}) => Response(
      status,
      body: jsonEncode(body),
      headers: {'Content-Type': 'application/json; charset=utf-8'},
    );

String? _accountId(Request req) {
  final v = req.headers['x-account-id']?.trim();
  return (v == null || v.isEmpty) ? null : v;
}

Future<dynamic> _getInternal(String url) async {
  try {
    final res = await http
        .get(Uri.parse(url), headers: {'X-Internal-Token': _internalToken})
        .timeout(const Duration(seconds: 6));
    if (res.statusCode == 200 && res.bodyBytes.isNotEmpty) {
      return jsonDecode(utf8.decode(res.bodyBytes));
    }
    return null;
  } catch (_) {
    return null;
  }
}

Future<void> main() async {
  final dbPath = _env['ASSISTANT_SQLITE_PATH'] ?? '/data/assistant.db';
  final store = AssistantHistoryStore(dbPath);
  final engine = OpenAiAssistantEngine(_env['OPENAI_API_KEY'] ?? '', _env['OPENAI_MODEL'] ?? 'gpt-4o-mini-2024-07-18');

  final router = Router();

  Response healthHandler(Request _) {
    final dbOk = store.ping();
    return _json({
      'status': dbOk ? 'UP' : 'DOWN',
      'language': 'Dart 3 (Shelf)',
      'database': 'SQLite',
      'llm': engine.status(),
    });
  }

  router.get('/actuator/health', healthHandler);
  router.get('/health', healthHandler);

  router.get('/v3/api-docs', (Request _) {
    return _json({
      'openapi': '3.0.3',
      'info': {
        'title': 'FrameNote · Servicio Asistente IA (Dart 3 + Shelf + SQLite + OpenAI)',
        'version': '2.0.0',
      },
      'paths': {
        '/api/assistant/recommendations': {'get': {'summary': 'Recomendaciones priorizadas de entregas'}},
        '/api/assistant/versions/{versionId}/analyze': {'post': {'summary': 'Analizar video y generar paquete IA'}},
        '/api/assistant/chat': {'post': {'summary': 'Chat con asistente IA'}},
        '/api/assistant/history': {'get': {'summary': 'Historial de análisis en SQLite'}},
      },
    });
  });

  router.get('/api/assistant/recommendations', (Request req) async {
    final acc = _accountId(req);
    if (acc == null) return _json({'error': 'No autenticado', 'code': 'AUTHENTICATION_FAILED'}, status: 401);

    final rawProjects = await _getInternal('$_espaciosUrl/internal/accounts/${Uri.encodeComponent(acc)}/dashboard');
    final projects = rawProjects is List ? rawProjects : const [];
    final summaries = <String, Map<String, dynamic>>{};
    for (final p in projects.take(15)) {
      if (p is! Map<String, dynamic>) continue;
      final inner = p['project'] is Map<String, dynamic> ? p['project'] as Map<String, dynamic> : p;
      final pid = inner['id']?.toString();
      if (pid != null && pid.isNotEmpty) {
        final s = await _getInternal('$_revisionesUrl/internal/projects/${Uri.encodeComponent(pid)}/review-summary');
        if (s is Map<String, dynamic>) summaries[pid] = s;
      }
    }

    final ranked = scoreProjectsForRecommendation(projects, summaries);
    final llmInfo = engine.status();
    final topMsg = 'Tienes ${ranked.length} proyectos activos priorizados. ' +
        (ranked.isNotEmpty
            ? 'Recomendación inmediata: «${ranked[0]['projectName']}» (${(ranked[0]['reasons'] as List).join(', ')}).'
            : 'Crea o sube un video en tu espacio para recibir recomendaciones.');

    return _json({
      'summary': topMsg,
      'llmConnected': llmInfo['aiConnected'],
      'configuredModel': llmInfo['configuredModel'],
      'recommendations': ranked,
    });
  });

  router.post('/api/assistant/versions/<versionId>/analyze', (Request req, String versionId) async {
    final acc = _accountId(req);
    if (acc == null) return _json({'error': 'No autenticado', 'code': 'AUTHENTICATION_FAILED'}, status: 401);

    final metaRes = await http
        .get(
          Uri.parse('$_videosUrl/internal/versions/${Uri.encodeComponent(versionId)}/metadata?accountId=${Uri.encodeQueryComponent(acc)}'),
          headers: {'X-Internal-Token': _internalToken},
        )
        .timeout(const Duration(seconds: 6));
    if (metaRes.statusCode == 403) return _json({'error': 'Sin acceso al video', 'code': 'FORBIDDEN'}, status: 403);
    if (metaRes.statusCode == 404) return _json({'error': 'Versión de video no encontrada', 'code': 'NOT_FOUND'}, status: 404);
    if (metaRes.statusCode >= 400) return _json({'error': 'Error al consultar metadatos del video'}, status: metaRes.statusCode);

    final meta = jsonDecode(utf8.decode(metaRes.bodyBytes)) as Map<String, dynamic>;
    final rawAnns = await _getInternal(
      '$_revisionesUrl/internal/versions/${Uri.encodeComponent(versionId)}/annotations?accountId=${Uri.encodeQueryComponent(acc)}',
    );
    final annotations = rawAnns is List ? rawAnns : const [];
    final pid = meta['projectId']?.toString() ?? '';
    final projCtx = pid.isNotEmpty
        ? await _getInternal('$_espaciosUrl/internal/projects/${Uri.encodeComponent(pid)}/context?accountId=${Uri.encodeQueryComponent(acc)}')
        : null;
    final projectName = (projCtx is Map && projCtx['name'] != null) ? projCtx['name'].toString() : '';

    final (usedEngine, analysis) = await engine.enhanceVideoAnalysis(meta, annotations, projectName);
    final saved = store.save(acc, 'VIDEO_VERSION', versionId, usedEngine, analysis);
    return _json(saved);
  });

  router.post('/api/assistant/chat', (Request req) async {
    final acc = _accountId(req);
    if (acc == null) return _json({'error': 'No autenticado', 'code': 'AUTHENTICATION_FAILED'}, status: 401);

    Map<String, dynamic> body;
    try {
      body = jsonDecode(await req.readAsString()) as Map<String, dynamic>;
    } catch (_) {
      return _json({'error': 'JSON inválido'}, status: 400);
    }
    final question = (body['question']?.toString() ?? '').trim();
    if (question.length < 3 || question.length > 600) {
      return _json({'error': 'La pregunta debe tener entre 3 y 600 caracteres'}, status: 400);
    }
    final versionId = body['versionId']?.toString();
    final projectId = body['projectId']?.toString();
    final parts = <String>[];
    var notes = '';

    if (versionId != null && versionId.isNotEmpty) {
      final meta = await _getInternal(
        '$_videosUrl/internal/versions/${Uri.encodeComponent(versionId)}/metadata?accountId=${Uri.encodeQueryComponent(acc)}',
      );
      final rawAnns = await _getInternal(
        '$_revisionesUrl/internal/versions/${Uri.encodeComponent(versionId)}/annotations?accountId=${Uri.encodeQueryComponent(acc)}',
      );
      final anns = rawAnns is List ? rawAnns : const [];
      final openCnt = anns
          .whereType<Map<String, dynamic>>()
          .where((a) => const ['PENDING', 'REOPENED', 'IN_PROGRESS'].contains(a['status']))
          .length;
            notes = anns
          .whereType<Map<String, dynamic>>()
          .take(12)
          .map((a) => '- [${formatTimestamp(a['timestampMs'])}] (${a['status']}): ${a['text'] ?? 'Marca gráfica en video'}')
          .join('\n');
      if (meta is Map<String, dynamic>) {
        parts.add(
          'Video «${meta['videoTitle']}» v${meta['version']} (${meta['originalFormat']}), $openCnt observaciones abiertas de ${anns.length} totales',
        );
      }
    } else {
      final rawProjects = await _getInternal('$_espaciosUrl/internal/accounts/${Uri.encodeComponent(acc)}/dashboard');
      final projects = rawProjects is List ? rawProjects : const [];
      final overdueCnt = projects.whereType<Map<String, dynamic>>().where((p) => p['overdue'] == true).length;
      parts.add('${projects.length} proyectos visibles, $overdueCnt vencidos');
    }

    final contextStr = parts.join('; ');
    final (usedEngine, answer) = await engine.chatReply(question, contextStr, notes: notes);
    store.save(acc, 'CHAT', versionId ?? projectId ?? 'dashboard', usedEngine, {
      'question': question,
      'answer': answer,
    });
    return _json({'answer': answer, 'engine': usedEngine, 'contextUsed': contextStr});
  });

  router.get('/api/assistant/history', (Request req) {
    final acc = _accountId(req);
    if (acc == null) return _json({'error': 'No autenticado', 'code': 'AUTHENTICATION_FAILED'}, status: 401);
    return _json(store.listByAccount(acc, limit: 15));
  });

  final port = int.tryParse(_env['PORT'] ?? '8088') ?? 8088;
  final handler = const Pipeline().addHandler(router.call);
  final server = await io.serve(handler, InternetAddress.anyIPv4, port);
  stdout.writeln('servicio-asistente (Dart 3 / Shelf) escuchando en :${server.port}');
}
