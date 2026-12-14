//! Web origins of URLs. Moved out of the legacy page bridge (`webview/bridge.rs`, not ported), which
//! extensions use it from (to find where a page's cookies are read).

/// The custom protocol's scheme (PROTOCOL.md §2.4). The protocol itself is not served in this
/// port, but its origin is still an origin.
pub const SCHEME: &str = "swaswa";

/// The origin of `url` (`scheme://host[:port]`, lower case) for `http`, `https` and the custom
/// protocol; None for anything else (`about:`, `data:`, `file:`, ...) or what is not a URL.
pub fn origin_of(url: &str) -> Option<String> {
    let uri: wry::http::Uri = url.parse().ok()?;
    let scheme = uri.scheme_str()?;
    if !matches!(scheme, "http" | "https" | SCHEME) {
        return None;
    }
    Some(format!("{scheme}://{}", uri.authority()?.as_str().to_ascii_lowercase()))
}

/// The origin of the page at `url`: its scheme and host, or `null` (opaque) for `about:`, `data:`,
/// given HTML and the like.
pub fn page_origin(url: &str) -> String {
    origin_of(url).unwrap_or_else(|| "null".to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn origins_are_scheme_and_authority_of_web_urls_only() {
        assert_eq!(origin_of("https://Example.COM/my/path?q=1").as_deref(), Some("https://example.com"));
        assert_eq!(origin_of("http://127.0.0.1:8123/").as_deref(), Some("http://127.0.0.1:8123"));
        assert_eq!(origin_of("file:///etc/passwd"), None);
        assert_eq!(origin_of("not a url"), None);
        assert_eq!(page_origin("about:blank"), "null");
    }
}
