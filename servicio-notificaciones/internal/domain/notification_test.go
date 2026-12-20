package domain

import (
	"strings"
	"testing"
	"time"
)

func TestSafeLinkRejectsExternalUrlsAndAcceptsInternalRoutes(t *testing.T) {
	if got := SafeLink("https://evil.example.com/phish"); got != nil {
		t.Fatalf("esperaba nil para URL externa, obtuvo %v", *got)
	}
	if got := SafeLink("javascript:alert(1)"); got != nil {
		t.Fatalf("esperaba nil para esquema javascript")
	}
	valid := SafeLink("/versions/abc-123_45")
	if valid == nil || *valid != "/versions/abc-123_45" {
		t.Fatalf("esperaba ruta interna válida, obtuvo %v", valid)
	}
}

func TestNormalizeMessageValidatesAndTruncates(t *testing.T) {
	if _, err := NormalizeMessage("   "); err == nil {
		t.Fatalf("esperaba error con mensaje vacío")
	}
	longMsg := strings.Repeat("a", 1200)
	normalized, err := NormalizeMessage(longMsg)
	if err != nil {
		t.Fatalf("error inesperado: %v", err)
	}
	if len([]rune(normalized)) != 1000 {
		t.Fatalf("esperaba longitud 1000, obtuvo %d", len([]rune(normalized)))
	}
}

func TestUniqueRecipientsDeduplicatesAndSkipsBlank(t *testing.T) {
	got := UniqueRecipients([]string{"u1", " ", "u2", "u1", "u3"})
	if len(got) != 3 || got[0] != "u1" || got[1] != "u2" || got[2] != "u3" {
		t.Fatalf("resultado inesperado: %v", got)
	}
	n := NewNotification("u1", "Hola", "/projects/p1", time.Now())
	if n.ID == "" || n.Read || n.Link == nil {
		t.Fatalf("notificación mal construida: %+v", n)
	}
}
