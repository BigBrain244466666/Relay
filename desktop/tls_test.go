package main

import (
	"bytes"
	"crypto/tls"
	"crypto/x509"
	"os"
	"path/filepath"
	"testing"
)

func TestPersistentTLS(t *testing.T) {
	d := t.TempDir()
	if e := ensureTLS(d); e != nil {
		t.Fatal(e)
	}
	p := filepath.Join(d, "relay-cert.pem")
	first, _ := os.ReadFile(p)
	if e := ensureTLS(d); e != nil {
		t.Fatal(e)
	}
	second, _ := os.ReadFile(p)
	if !bytes.Equal(first, second) {
		t.Fatal("identity changed")
	}
	pair, e := tls.LoadX509KeyPair(p, filepath.Join(d, "relay-key.pem"))
	if e != nil {
		t.Fatal(e)
	}
	cert, e := x509.ParseCertificate(pair.Certificate[0])
	if e != nil || cert.Subject.CommonName != "Relay Music private device server" {
		t.Fatal("bad identity", e)
	}
}
