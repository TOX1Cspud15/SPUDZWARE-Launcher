//! Fabric's JSON reader accepts literal line breaks in metadata strings.
//! Normalize those characters without altering dependency values or disabling validation.
use anyhow::{Context,Result};
use serde_json::Value;
pub fn parse(bytes:&[u8])->Result<Value>{
 if let Ok(value)=serde_json::from_slice(bytes){return Ok(value);}
 let source=std::str::from_utf8(bytes)?;let mut out=String::with_capacity(source.len());let mut quoted=false;let mut escaped=false;
 for c in source.chars(){if quoted{if escaped{out.push(c);escaped=false;continue;}if c=='\\'{out.push(c);escaped=true;continue;}if c=='"'{quoted=false;out.push(c);continue;}if c<' '{out.push_str(&format!("\\u{:04x}",c as u32));continue;}}else if c=='"'{quoted=true;}out.push(c);}
 Ok(serde_json::from_str(&out).context("Invalid Fabric mod metadata")?)
}
#[cfg(test)]mod tests{use super::*;#[test]fn preserves_literal_multiline_description_and_still_rejects_invalid_dependencies(){let v=parse(b"{\"id\":\"example\",\"description\":\"a\nb\",\"depends\":{\"minecraft\":\"1.21.1\"}}").unwrap();assert_eq!(v["description"],"a\nb");assert_eq!(v["depends"]["minecraft"],"1.21.1");assert!(parse(b"{\"id\":").is_err());}}
