# frozen_string_literal: true

require "json"

module RevisionRules
  MAX_TEXT_LENGTH = 2000
  MAX_GEOMETRY_LENGTH = 200_000
  MAX_PATHS = 200
  MAX_POINTS = 5000

  class RuleError < StandardError
    attr_reader :status

    def initialize(message, status = 400)
      super(message)
      @status = status
    end
  end

  module_function

  def valid_timestamp!(ms, duration_ms)
    ms_i = ms.to_i
    dur_i = duration_ms.to_i
    raise RuleError.new("Instante fuera de la duración del video", 400) if dur_i <= 0 || ms_i < 0 || ms_i >= dur_i
  end

  def valid_coordinates!(x, y)
    has_x = !x.nil?
    has_y = !y.nil?
    raise RuleError.new("Ambas coordenadas deben existir", 400) if has_x != has_y
    return unless has_x

    xf = Float(x)
    yf = Float(y)
    if !xf.finite? || !yf.finite? || xf < 0 || xf > 1 || yf < 0 || yf > 1
      raise RuleError.new("Coordenadas fuera de 0..1", 400)
    end
  rescue ArgumentError, TypeError
    raise RuleError.new("Coordenadas fuera de 0..1", 400)
  end

  def valid_text!(value)
    if !value.is_a?(String) || value.strip.empty? || value.length > MAX_TEXT_LENGTH
      raise RuleError.new("El texto debe tener entre 1 y #{MAX_TEXT_LENGTH} caracteres", 400)
    end
    value.strip
  end

  def valid_transition!(current, nxt)
    ok = case current
         when "PENDING" then %w[IN_PROGRESS RESOLVED].include?(nxt)
         when "IN_PROGRESS" then nxt == "RESOLVED"
         when "RESOLVED" then nxt == "REOPENED"
         when "REOPENED" then %w[IN_PROGRESS RESOLVED].include?(nxt)
         else false
         end
    raise RuleError.new("Transición de observación inválida", 400) unless ok
  end

  def validate_geometry!(geometry_json)
    raise RuleError.new("El dibujo es demasiado grande", 400) if geometry_json.length > MAX_GEOMETRY_LENGTH

    root = begin
      JSON.parse(geometry_json)
    rescue JSON::ParserError
      raise RuleError.new("El dibujo no tiene un formato válido", 400)
    end

    paths = root.is_a?(Hash) ? root["paths"] : nil
    if !paths.is_a?(Array) || paths.empty? || paths.length > MAX_PATHS
      raise RuleError.new("El dibujo no tiene trazos válidos", 400)
    end

    points = 0
    paths.each do |path|
      raise RuleError.new("Cada trazo necesita al menos dos puntos", 400) if !path.is_a?(Array) || path.length < 2

      path.each do |pt|
        raise RuleError.new("Punto de dibujo inválido", 400) if !pt.is_a?(Array) || pt.length != 2

        pt.each do |v|
          if !v.is_a?(Numeric) || !v.to_f.finite? || v < 0 || v > 1
            raise RuleError.new("Las coordenadas del dibujo deben estar entre 0 y 1", 400)
          end
        end
        points += 1
        raise RuleError.new("El dibujo tiene demasiados puntos", 400) if points > MAX_POINTS
      end
    end

    return unless root.key?("colors")

    colors = root["colors"]
    raise RuleError.new("Colores de dibujo inválidos", 400) if !colors.is_a?(Array) || colors.length > paths.length

    colors.each do |c|
      raise RuleError.new("Color de trazo inválido", 400) unless c.is_a?(String) && c.match?(/\A#[0-9a-fA-F]{6}\z/)
    end
  end
end
