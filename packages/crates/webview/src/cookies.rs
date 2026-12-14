//! Feature `cookie-store`: the whole cookie store of a view's profile, read and written
//! (`view.<view>.cookies.all|set|delete`, PROTOCOL.md §5.3). Values are credentials: never logged,
//! never in an error.

use wry::cookie::{Cookie, SameSite};

use crate::payload::{self, CookieBody, Outcome};
use crate::runtime::{cookie_records, Instance};

/// The `view.<view>.cookies.*` subjects of this feature, for a window Java opened.
pub(crate) fn on_view(action: &str, payload: &[u8], instance: &Instance) -> Outcome {
    let webview = &instance.webview;
    match action {
        "all" => match webview.cookies() {
            Ok(cookies) => Outcome::json(&cookie_records(cookies)),
            Err(error) => Outcome::error(500, error.to_string()),
        },
        "set" | "delete" => {
            let cookie = payload::json::<CookieBody>(payload)
                .and_then(|body| on_the_pages_site(body, webview.url().ok().as_deref()))
                .and_then(cookie);
            match cookie {
                Ok(cookie) => {
                    let done = if action == "set" { webview.set_cookie(&cookie) } else { webview.delete_cookie(&cookie) };
                    match done {
                        Ok(()) => Outcome::ok(),
                        Err(error) => Outcome::error(500, error.to_string()),
                    }
                }
                Err(error) => error,
            }
        }
        _ => Outcome::error(404, format!("no subject 'view.*.cookies.{action}'")),
    }
}

/// A cookie without a domain is the page's own site's (WebView2 cannot set one without); `400`
/// when the page has no site (about:blank, data:, given HTML).
fn on_the_pages_site(mut body: CookieBody, page: Option<&str>) -> Result<CookieBody, Outcome> {
    if body.domain.as_deref().is_some_and(|d| !d.is_empty()) {
        return Ok(body);
    }
    match page.and_then(host_of) {
        Some(host) => {
            body.domain = Some(host);
            Ok(body)
        }
        None => Err(Outcome::error(400, "this page has no site of its own (about:blank, data:): give the cookie a domain")),
    }
}

/// The host of an http(s) URL (`https://a.example.com:8080/x` → `a.example.com`); None for any other.
fn host_of(url: &str) -> Option<String> {
    let uri: wry::http::Uri = url.parse().ok()?;
    if !matches!(uri.scheme_str(), Some("http" | "https")) {
        return None;
    }
    let host = uri.host()?.trim_start_matches('[').trim_end_matches(']');
    (!host.is_empty()).then(|| host.to_ascii_lowercase())
}

/// The cookie wry sets or deletes; `400` for a name or value a cookie cannot hold. The errors
/// never repeat the value.
fn cookie(body: CookieBody) -> Result<Cookie<'static>, Outcome> {
    let token = |s: &str| !s.is_empty() && s.chars().all(|c| c.is_ascii_graphic() && !"()<>@,;:\\\"/[]?={}".contains(c));
    if !token(&body.name) {
        return Err(Outcome::error(400, "a cookie's name is a token: letters, digits and !#$%&'*+-.^_`|~"));
    }
    if body.value.chars().any(|c| c.is_control() || matches!(c, ';' | ',' | '"' | '\\' | ' ')) {
        return Err(Outcome::error(400, "a cookie's value cannot hold spaces, ; , \" \\ or control characters"));
    }
    let same_site = match body.same_site.as_deref() {
        None => None,
        Some("Strict") => Some(SameSite::Strict),
        Some("Lax") => Some(SameSite::Lax),
        Some("None") => Some(SameSite::None),
        Some(_) => return Err(Outcome::error(400, "sameSite is Strict, Lax or None")),
    };
    let mut cookie = Cookie::new(body.name, body.value);
    if let Some(domain) = body.domain.filter(|d| !d.is_empty()) {
        cookie.set_domain(domain);
    }
    cookie.set_path(body.path.filter(|p| !p.is_empty()).unwrap_or_else(|| "/".into()));
    cookie.set_secure(body.secure);
    cookie.set_http_only(body.http_only);
    if let Some(same_site) = same_site {
        cookie.set_same_site(same_site);
    }
    if let Some(seconds) = body.max_age {
        cookie.set_max_age(wry::cookie::time::Duration::seconds(seconds));
    }
    Ok(cookie)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn body(json: &str) -> CookieBody {
        payload::json(json.as_bytes()).unwrap()
    }

    #[test]
    fn a_pages_host_is_its_cookies_domain() {
        assert_eq!(host_of("https://swaswa.localhost/app/index.html").as_deref(), Some("swaswa.localhost"));
        assert_eq!(host_of("http://A.Example.com:8080/x?y#z").as_deref(), Some("a.example.com"));
        assert_eq!(host_of("about:blank"), None);
        assert_eq!(host_of("data:text/html,x"), None);
    }

    #[test]
    fn a_cookie_without_a_domain_takes_the_pages() {
        let given = on_the_pages_site(body(r#"{"name":"a"}"#), Some("https://example.com/x")).ok().unwrap();
        assert_eq!(given.domain.as_deref(), Some("example.com"));
        assert_eq!(on_the_pages_site(body(r#"{"name":"a"}"#), Some("about:blank")).err().unwrap().status, 400);
        let kept = on_the_pages_site(body(r#"{"name":"a","domain":".other.org"}"#), None).ok().unwrap();
        assert_eq!(kept.domain.as_deref(), Some(".other.org"));
    }

    #[test]
    fn cookies_that_cannot_be_are_refused_without_their_value() {
        let error = cookie(body(r#"{"name":"a","value":"se cret","domain":"x.org"}"#)).err().unwrap();
        assert_eq!(error.status, 400);
        assert!(!String::from_utf8_lossy(&error.body).contains("se cret"));
        assert_eq!(cookie(body(r#"{"name":"a b","domain":"x.org"}"#)).err().unwrap().status, 400);
        assert_eq!(cookie(body(r#"{"name":"a","sameSite":"Loose","domain":"x.org"}"#)).err().unwrap().status, 400);
        let made = cookie(body(r#"{"name":"sid","value":"v","domain":"x.org","sameSite":"Lax","maxAge":60}"#)).ok().unwrap();
        assert_eq!((made.name(), made.path(), made.same_site()), ("sid", Some("/"), Some(SameSite::Lax)));
    }
}
