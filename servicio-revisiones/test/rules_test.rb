# frozen_string_literal: true

require "minitest/autorun"
require_relative "../lib/rules"

class RulesTest < Minitest::Test
  def test_valid_timestamp
    RevisionRules.valid_timestamp!(1500, 10_000)
    assert_raises(RevisionRules::RuleError) { RevisionRules.valid_timestamp!(-1, 10_000) }
    assert_raises(RevisionRules::RuleError) { RevisionRules.valid_timestamp!(10_000, 10_000) }
  end

  def test_valid_coordinates
    RevisionRules.valid_coordinates!(0.25, 0.75)
    RevisionRules.valid_coordinates!(nil, nil)
    assert_raises(RevisionRules::RuleError) { RevisionRules.valid_coordinates!(0.5, nil) }
    assert_raises(RevisionRules::RuleError) { RevisionRules.valid_coordinates!(1.5, 0.2) }
  end

  def test_valid_transition
    RevisionRules.valid_transition!("PENDING", "RESOLVED")
    RevisionRules.valid_transition!("RESOLVED", "REOPENED")
    assert_raises(RevisionRules::RuleError) { RevisionRules.valid_transition!("RESOLVED", "IN_PROGRESS") }
  end

  def test_validate_geometry
    RevisionRules.validate_geometry!('{"paths":[[[0.1,0.2],[0.5,0.6]]],"colors":["#ff00aa"]}')
    assert_raises(RevisionRules::RuleError) { RevisionRules.validate_geometry!('{"paths":[[[1.5,0.2],[0.5,0.6]]]}') }
  end
end
