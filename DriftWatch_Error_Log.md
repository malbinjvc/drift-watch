# DriftWatch Error Log

## Error 1: test-not-found-route JSON EOF error

**Date:** 2026-03-13

**Test:** `test-not-found-route`

**Symptom:**
The test `test-not-found-route` was failing with a JSON EOF / parse error when attempting to parse the response body from an unknown route (e.g., `GET /api/nonexistent`). The test helper `get-json` attempted to parse the response body as JSON, but the body was not a valid JSON string.

**Root Cause:**
The `route/not-found` handler in `core.clj` was returning a raw Clojure map as the response body instead of a properly serialized JSON string. Compojure's `route/not-found` wraps the provided value as the response body, but `wrap-json-response` middleware only serializes Clojure maps when they appear as the `:body` of a proper Ring response map. When a raw map was passed directly to `route/not-found`, the JSON serialization was not applied correctly, resulting in a malformed response body that could not be parsed.

**Fix:**
Changed the `route/not-found` handler to return a proper Ring response map with an already-serialized JSON string as the body and the correct content type:
```clojure
(route/not-found (resp/content-type
                   {:status 404
                    :body "{\"error\":{\"message\":\"Not found\"}}"}
                   "application/json"))
```

This ensures the 404 response always returns a valid JSON body that the test helper can parse without encountering an EOF error.

**Status:** Resolved. All tests passing.
