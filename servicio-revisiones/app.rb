# frozen_string_literal: true

require "sinatra/base"
require "json"
require "pg"
require "net/http"
require "uri"
require "securerandom"
require "time"
require_relative "lib/rules"

class RevisionesApp < Sinatra::Base
  set :bind, "0.0.0.0"
  set :port, Integer(ENV.fetch("PORT", "8084"))
  set :show_exceptions, false
  set :host_authorization, { permitted_hosts: [] }

  INTERNAL_TOKEN = ENV.fetch("INTERNAL_TOKEN", "dev-only-internal-token-0123456789")
  VIDEOS_URL = ENV.fetch("VIDEOS_URL", "http://servicio-videos:8083").sub(%r{/+\z}, "")
  ESPACIOS_URL = ENV.fetch("ESPACIOS_URL", "http://servicio-espacios:8082").sub(%r{/+\z}, "")
  IDENTIDAD_URL = ENV.fetch("IDENTIDAD_URL", "http://servicio-identidad:8081").sub(%r{/+\z}, "")
  NOTIFICACIONES_URL = ENV.fetch("NOTIFICACIONES_URL", "http://servicio-notificaciones:8086").sub(%r{/+\z}, "")

  def self.open_db
    PG.connect(
      host: ENV.fetch("DB_HOST", "postgres"),
      port: Integer(ENV.fetch("DB_PORT", "5432")),
      dbname: ENV.fetch("DB_NAME", "revisiones"),
      user: ENV.fetch("DB_USERNAME", "framenote"),
      password: ENV.fetch("DB_PASSWORD", "framenote_dev")
    )
  end

  def self.init_schema!
    conn = open_db
    conn.exec(<<~SQL)
      CREATE TABLE IF NOT EXISTS annotation_records (
        id            varchar(255) PRIMARY KEY,
        version_id    varchar(255),
        author_id     varchar(255),
        timestamp_ms  bigint NOT NULL DEFAULT 0,
        x             double precision,
        y             double precision,
        text          varchar(4000),
        geometry_json text,
        status        varchar(255),
        created_at    timestamp(6) with time zone
      );
      CREATE TABLE IF NOT EXISTS comment_records (
        id            varchar(255) PRIMARY KEY,
        annotation_id varchar(255),
        author_id     varchar(255),
        text          varchar(4000),
        created_at    timestamp(6) with time zone
      );
      CREATE INDEX IF NOT EXISTS ix_annotation_version ON annotation_records (version_id);
      CREATE INDEX IF NOT EXISTS ix_comment_annotation ON comment_records (annotation_id);
    SQL
  ensure
    conn&.close
  end

  before do
    content_type :json
  end

  error RevisionRules::RuleError do
    err = env["sinatra.error"]
    status err.status
    { error: err.message }.to_json
  end

  error do
    err = env["sinatra.error"]
    warn "[servicio-revisiones] error: #{err.class}: #{err.message}"
    status 500
    { error: "Error interno del servicio de revisiones" }.to_json
  end

  helpers do
    def with_db
      conn = RevisionesApp.open_db
      yield conn
    ensure
      conn&.close
    end

    def json_body
      raw = request.body.read
      return {} if raw.nil? || raw.strip.empty?
      JSON.parse(raw)
    rescue JSON::ParserError
      raise RevisionRules::RuleError.new("JSON inválido", 400)
    end

    def require_account!
      id = request.env["HTTP_X_ACCOUNT_ID"].to_s.strip
      raise RevisionRules::RuleError.new("No autenticado", 401) if id.empty?
      id
    end

    def require_internal!
      tok = request.env["HTTP_X_INTERNAL_TOKEN"].to_s
      raise RevisionRules::RuleError.new("Token interno inválido", 401) if tok != INTERNAL_TOKEN
    end

    def internal_http(method, url, payload = nil, ignore_errors: false)
      uri = URI.parse(url)
      http = Net::HTTP.new(uri.host, uri.port)
      http.open_timeout = 5
      http.read_timeout = 10
      req = method == :post ? Net::HTTP::Post.new(uri.request_uri) : Net::HTTP::Get.new(uri.request_uri)
      req["X-Internal-Token"] = INTERNAL_TOKEN
      req["Content-Type"] = "application/json"
      req.body = payload.to_json if payload
      res = http.request(req)
      parsed = res.body && !res.body.empty? ? (JSON.parse(res.body) rescue nil) : nil
      if res.code.to_i >= 400
        return nil if ignore_errors
        msg = parsed.is_a?(Hash) ? (parsed["error"] || parsed["message"]) : nil
        raise RevisionRules::RuleError.new(msg || "Error interno (#{res.code})", res.code.to_i)
      end
      parsed
    rescue RevisionRules::RuleError
      raise
    rescue StandardError => e
      return nil if ignore_errors
      raise RevisionRules::RuleError.new("Servicio interno no disponible: #{e.message}", 502)
    end

    def version_context(vid, account_id)
      qs = URI.encode_www_form(accountId: account_id)
      internal_http(:get, "#{VIDEOS_URL}/internal/versions/#{URI.encode_uri_component(vid)}/context?#{qs}")
    end

    def project_members(pid, account_id)
      qs = URI.encode_www_form(accountId: account_id)
      res = internal_http(:get, "#{ESPACIOS_URL}/internal/projects/#{URI.encode_uri_component(pid)}/context?#{qs}")
      res.is_a?(Hash) && res["members"].is_a?(Array) ? res["members"] : []
    end

    def latest_versions(pid)
      res = internal_http(:get, "#{VIDEOS_URL}/internal/projects/#{URI.encode_uri_component(pid)}/latest-versions")
      res.is_a?(Array) ? res : []
    end

    def lookup_names(ids)
      distinct = ids.compact.uniq
      return {} if distinct.empty?
      res = internal_http(:post, "#{IDENTIDAD_URL}/internal/accounts/lookup", { ids: distinct }, ignore_errors: true)
      return {} unless res.is_a?(Array)
      res.each_with_object({}) { |acc, h| h[acc["id"]] = acc["name"] || "Cuenta" if acc["id"] }
    end

    def notify(recipient_ids, message, link = nil)
      distinct = recipient_ids.compact.uniq
      return if distinct.empty?
      payload = { recipientIds: distinct, message: message }
      payload[:link] = link if link
      internal_http(:post, "#{NOTIFICACIONES_URL}/internal/notifications", payload, ignore_errors: true)
    end

    def record_audit(pid, actor_id, action)
      internal_http(:post, "#{ESPACIOS_URL}/internal/projects/#{URI.encode_uri_component(pid)}/audit",
                    { actorId: actor_id, action: action }, ignore_errors: true)
    end

    def allow!(version, roles)
      raise RevisionRules::RuleError.new("Sin acceso al proyecto", 403) if version["role"].nil?
      raise RevisionRules::RuleError.new("Tu rol no permite esta acción", 403) unless roles.include?(version["role"])
    end

    def require_current!(version)
      raise RevisionRules::RuleError.new("Proyecto no editable: está aprobado o archivado", 400) unless version["editable"]
      raise RevisionRules::RuleError.new("La versión anterior es de solo lectura", 400) unless version["latest"]
    end

    def iso_time(val)
      return nil if val.nil?
      Time.parse(val.to_s).utc.iso8601(3)
    rescue ArgumentError
      val.to_s
    end

    def map_annotation(row, names)
      {
        id: row["id"],
        versionId: row["version_id"],
        authorId: row["author_id"],
        authorName: names[row["author_id"]] || "Cuenta",
        timestampMs: row["timestamp_ms"].to_i,
        x: row["x"].nil? ? nil : row["x"].to_f,
        y: row["y"].nil? ? nil : row["y"].to_f,
        text: row["text"],
        geometryJson: row["geometry_json"],
        status: row["status"],
        createdAt: iso_time(row["created_at"])
      }
    end

    def find_annotation!(conn, id)
      res = conn.exec_params("SELECT * FROM annotation_records WHERE id = $1", [id])
      raise RevisionRules::RuleError.new("Recurso no encontrado", 404) if res.ntuples == 0 || res[0]["status"] == "DELETED"
      res[0]
    end

    def build_summary(pid)
      latest = latest_versions(pid)
      videos = []
      open_t = 0
      prog_t = 0
      res_t = 0
      with_db do |conn|
        latest.each do |v|
          rows = conn.exec_params("SELECT status FROM annotation_records WHERE version_id = $1", [v["versionId"]])
          o = 0; p_cnt = 0; r = 0
          rows.each do |row|
            case row["status"]
            when "PENDING", "REOPENED" then o += 1
            when "IN_PROGRESS" then p_cnt += 1
            when "RESOLVED" then r += 1
            end
          end
          videos << {
            videoId: v["videoId"],
            videoTitle: v["videoTitle"],
            versionId: v["versionId"],
            version: v["version"].to_i,
            open: o,
            inProgress: p_cnt,
            resolved: r
          }
          open_t += o; prog_t += p_cnt; res_t += r
        end
      end
      total = open_t + prog_t + res_t
      progress = total == 0 ? 100 : ((res_t * 100.0) / total).round
      { open: open_t, inProgress: prog_t, resolved: res_t, unresolved: open_t + prog_t, total: total, progress: progress, videos: videos }
    end

    def list_annotations_for(vid, actor)
      version_context(vid, actor)
      rows = with_db do |conn|
        conn.exec_params(
          "SELECT * FROM annotation_records WHERE version_id = $1 AND status <> 'DELETED' ORDER BY timestamp_ms ASC, created_at ASC",
          [vid]
        ).to_a
      end
      names = lookup_names(rows.map { |r| r["author_id"] })
      rows.map { |r| map_annotation(r, names) }
    end
  end

  get "/actuator/health" do
    with_db { |conn| conn.exec("SELECT 1") }
    { status: "UP", service: "servicio-revisiones", runtime: "Ruby 3.3 (Sinatra)" }.to_json
  end

  get "/v3/api-docs" do
    {
      openapi: "3.0.3",
      info: { title: "FrameNote · Servicio de Revisiones (Ruby 3.3 / Sinatra)", version: "2.0.0" },
      paths: {
        "/api/versions/{vid}/annotations" => { get: { summary: "Listar observaciones" }, post: { summary: "Crear observación" } },
        "/api/annotations/{aid}/comments" => { get: { summary: "Listar comentarios" }, post: { summary: "Comentar observación" } },
        "/api/annotations/{aid}/status" => { patch: { summary: "Cambiar estado" } },
        "/api/annotations/{aid}" => { delete: { summary: "Eliminar observación" } },
        "/api/projects/{pid}/review-summary" => { get: { summary: "Resumen de revisión" } }
      }
    }.to_json
  end

  post "/api/versions/:vid/annotations" do
    actor = require_account!
    body = json_body
    version = version_context(params["vid"], actor)
    allow!(version, %w[OWNER EDITOR REVIEWER])
    require_current!(version)
    raise RevisionRules::RuleError.new("Versión no disponible", 400) unless version["status"] == "AVAILABLE"

    ts = body["timestampMs"].to_i
    RevisionRules.valid_timestamp!(ts, version["durationMs"])
    RevisionRules.valid_coordinates!(body["x"], body["y"])

    text = body["text"]
    geom = body["geometryJson"]
    has_text = text.is_a?(String) && !text.strip.empty?
    has_draw = geom.is_a?(String) && !geom.strip.empty?
    raise RevisionRules::RuleError.new("Incluye texto o un dibujo", 400) if !has_text && !has_draw
    raise RevisionRules::RuleError.new("El comentario es demasiado largo", 400) if has_text && text.length > RevisionRules::MAX_TEXT_LENGTH
    RevisionRules.validate_geometry!(geom) if has_draw

    id = SecureRandom.uuid
    now = Time.now.utc
    clean_text = has_text ? text.strip : nil
    clean_geom = has_draw ? geom : nil
    x_val = body["x"].nil? ? nil : body["x"].to_f
    y_val = body["y"].nil? ? nil : body["y"].to_f

    with_db do |conn|
      conn.exec_params(
        "INSERT INTO annotation_records (id, version_id, author_id, timestamp_ms, x, y, text, geometry_json, status, created_at) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,'PENDING',$9)",
        [id, params["vid"], actor, ts, x_val, y_val, clean_text, clean_geom, now.iso8601(6)]
      )
    end

    names = lookup_names([actor])
    author = names[actor] || "Cuenta"
    recipients = project_members(version["projectId"], actor)
                 .select { |m| m["accountId"] != actor && %w[OWNER EDITOR].include?(m["role"]) }
                 .map { |m| m["accountId"] }
    notify(recipients, "#{author} dejó una observación en el segundo #{ts / 1000} de la versión #{version["version"]}", "/versions/#{params["vid"]}")
    record_audit(version["projectId"], actor, "ANNOTATION_CREATED:#{id}")

    {
      id: id, versionId: params["vid"], authorId: actor, authorName: author,
      timestampMs: ts, x: x_val, y: y_val, text: clean_text, geometryJson: clean_geom,
      status: "PENDING", createdAt: now.iso8601(3)
    }.to_json
  end

  get "/api/versions/:vid/annotations" do
    actor = require_account!
    list_annotations_for(params["vid"], actor).to_json
  end

  post "/api/annotations/:aid/comments" do
    actor = require_account!
    body = json_body
    ann = with_db { |conn| find_annotation!(conn, params["aid"]) }
    version = version_context(ann["version_id"], actor)
    allow!(version, %w[OWNER EDITOR REVIEWER])
    require_current!(version)

    clean_text = RevisionRules.valid_text!(body["text"])
    id = SecureRandom.uuid
    now = Time.now.utc
    with_db do |conn|
      conn.exec_params(
        "INSERT INTO comment_records (id, annotation_id, author_id, text, created_at) VALUES ($1,$2,$3,$4,$5)",
        [id, params["aid"], actor, clean_text, now.iso8601(6)]
      )
    end

    names = lookup_names([actor])
    author = names[actor] || "Cuenta"
    if ann["author_id"] != actor
      preview = clean_text.length <= 80 ? clean_text : "#{clean_text[0, 77]}…"
      notify([ann["author_id"]], "#{author} respondió tu observación: «#{preview}»", "/versions/#{ann["version_id"]}")
    end
    record_audit(version["projectId"], actor, "COMMENT_CREATED:#{id}")

    { id: id, annotationId: params["aid"], authorId: actor, authorName: author, text: clean_text, createdAt: now.iso8601(3) }.to_json
  end

  get "/api/annotations/:aid/comments" do
    actor = require_account!
    ann = with_db { |conn| find_annotation!(conn, params["aid"]) }
    version_context(ann["version_id"], actor)
    rows = with_db do |conn|
      conn.exec_params("SELECT * FROM comment_records WHERE annotation_id = $1 ORDER BY created_at ASC", [params["aid"]]).to_a
    end
    names = lookup_names(rows.map { |r| r["author_id"] })
    rows.map do |r|
      {
        id: r["id"], annotationId: r["annotation_id"], authorId: r["author_id"],
        authorName: names[r["author_id"]] || "Cuenta", text: r["text"], createdAt: iso_time(r["created_at"])
      }
    end.to_json
  end

  patch "/api/annotations/:aid/status" do
    actor = require_account!
    body = json_body
    nxt = body["state"].to_s
    ann = with_db { |conn| find_annotation!(conn, params["aid"]) }
    version = version_context(ann["version_id"], actor)
    allow!(version, %w[OWNER EDITOR])
    require_current!(version)
    RevisionRules.valid_transition!(ann["status"], nxt)

    with_db { |conn| conn.exec_params("UPDATE annotation_records SET status = $1 WHERE id = $2", [nxt, params["aid"]]) }
    ann["status"] = nxt

    if ann["author_id"] != actor
      who = lookup_names([actor])[actor] || "Cuenta"
      verb = case nxt
             when "RESOLVED" then "resolvió"
             when "IN_PROGRESS" then "está atendiendo"
             when "REOPENED" then "reabrió"
             else "actualizó"
             end
      notify([ann["author_id"]], "#{who} #{verb} tu observación del segundo #{ann["timestamp_ms"].to_i / 1000}", "/versions/#{ann["version_id"]}")
    end
    record_audit(version["projectId"], actor, "ANNOTATION_#{nxt}:#{params["aid"]}")
    names = lookup_names([ann["author_id"]])
    map_annotation(ann, names).to_json
  end

  delete "/api/annotations/:aid" do
    actor = require_account!
    ann = with_db { |conn| find_annotation!(conn, params["aid"]) }
    version = version_context(ann["version_id"], actor)
    if actor == ann["author_id"]
      allow!(version, %w[OWNER EDITOR REVIEWER])
    else
      allow!(version, %w[OWNER])
    end
    require_current!(version)
    with_db { |conn| conn.exec_params("UPDATE annotation_records SET status = 'DELETED' WHERE id = $1", [params["aid"]]) }
    record_audit(version["projectId"], actor, "ANNOTATION_DELETED:#{params["aid"]}")
    { deleted: true }.to_json
  end

  get "/api/projects/:pid/review-summary" do
    actor = require_account!
    project_members(params["pid"], actor)
    build_summary(params["pid"]).to_json
  end

  get "/internal/projects/:pid/review-summary" do
    require_internal!
    build_summary(params["pid"]).to_json
  end

  get "/internal/versions/:vid/annotations" do
    require_internal!
    list_annotations_for(params["vid"], params["accountId"].to_s).to_json
  end
end

if __FILE__ == $PROGRAM_NAME
  RevisionesApp.init_schema!
  RevisionesApp.run!
end
