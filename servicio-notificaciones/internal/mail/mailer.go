package mail

import (
	"fmt"
	"log"
	"net/mail"
	"net/smtp"
	"strings"
)

type Mailer struct {
	host     string
	port     string
	username string
	password string
	from     string
}

func NewMailer(host, port, username, password, from string) *Mailer {
	if strings.TrimSpace(port) == "" {
		port = "587"
	}
	if strings.TrimSpace(from) == "" {
		from = "FrameNote <no-reply@framenote.local>"
	}
	return &Mailer{
		host:     strings.TrimSpace(host),
		port:     strings.TrimSpace(port),
		username: strings.TrimSpace(username),
		password: password,
		from:     from,
	}
}

func (m *Mailer) SendAsync(to, subject, body string) {
	go func() {
		if m.host == "" {
			log.Printf("[CORREO-DEMO] Para: %s | Asunto: %s\n%s\n", to, subject, body)
			return
		}
		addr := m.host + ":" + m.port
		senderAddr := extractAddress(m.from)
		msg := fmt.Sprintf("From: %s\r\nTo: %s\r\nSubject: %s\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n%s",
			m.from, to, subject, body)

		var auth smtp.Auth
		if m.username != "" {
			auth = smtp.PlainAuth("", m.username, m.password, m.host)
		}
		if err := smtp.SendMail(addr, auth, senderAddr, []string{to}, []byte(msg)); err != nil {
			log.Printf("[CORREO-ERROR] No se pudo enviar correo a %s: %v", to, err)
			return
		}
		log.Printf("[CORREO-SMTP] Enviado a %s (%s)", to, subject)
	}()
}

func extractAddress(raw string) string {
	parsed, err := mail.ParseAddress(raw)
	if err != nil {
		return raw
	}
	return parsed.Address
}
