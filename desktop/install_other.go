//go:build !windows

package main

func installDesktop() (bool, error) { return false, nil }
