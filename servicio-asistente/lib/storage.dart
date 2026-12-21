import 'dart:convert';
import 'dart:io';
import 'package:sqlite3/sqlite3.dart';
import 'package:uuid/uuid.dart';

class AssistantHistoryStore {
  late final Database _db;
  final _uuid = const Uuid();

  AssistantHistoryStore(String dbPath) {
    if (dbPath == ':memory:') {
      _db = sqlite3.openInMemory();
    } else {
      Database? opened;
      try {
        File(dbPath).parent.createSync(recursive: true);
        opened = sqlite3.open(dbPath);
        opened.execute('PRAGMA user_version = 1');
      } catch (_) {
        opened?.dispose();
        const fallback = '/tmp/assistant.db';
        File(fallback).parent.createSync(recursive: true);
        opened = sqlite3.open(fallback);
      }
      _db = opened;
    }
    _initSchema();
  }

  void _initSchema() {
    _db.execute('''
      CREATE TABLE IF NOT EXISTS analysis_history (
        id TEXT PRIMARY KEY,
        account_id TEXT NOT NULL,
        target_type TEXT NOT NULL,
        target_id TEXT NOT NULL,
        engine TEXT NOT NULL,
        payload_json TEXT NOT NULL,
        created_at TEXT NOT NULL
      );
      CREATE INDEX IF NOT EXISTS idx_history_account_created
        ON analysis_history(account_id, created_at DESC);
    ''');
  }

  Map<String, dynamic> save(
    String accountId,
    String targetType,
    String targetId,
    String engine,
    Map<String, dynamic> payload,
  ) {
    final id = _uuid.v4();
    final createdAt = DateTime.now().toUtc().toIso8601String();
    _db.execute(
      '''INSERT INTO analysis_history
         (id, account_id, target_type, target_id, engine, payload_json, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?)''',
      [id, accountId, targetType, targetId, engine, jsonEncode(payload), createdAt],
    );
    return {'id': id, 'createdAt': createdAt, 'engine': engine, ...payload};
  }

  List<Map<String, dynamic>> listByAccount(String accountId, {int limit = 15}) {
    final rows = _db.select(
      '''SELECT id, target_type, target_id, engine, payload_json, created_at
         FROM analysis_history
         WHERE account_id = ?
         ORDER BY created_at DESC
         LIMIT ?''',
      [accountId, limit],
    );
    return rows
        .map((r) => {
              'id': r['id'],
              'targetType': r['target_type'],
              'targetId': r['target_id'],
              'engine': r['engine'],
              'analysis': jsonDecode(r['payload_json'] as String),
              'createdAt': r['created_at'],
            })
        .toList();
  }

  bool ping() {
    _db.select('SELECT 1');
    return true;
  }
}
