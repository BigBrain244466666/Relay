
 //! Read-only tag parsing. Artwork decoding is done on the dedicated worker.
use lofty::{config::ParseOptions,file::{TaggedFileExt,AudioFile},probe::Probe,tag::Accessor};
use relay_core::Track;
use std::{io::Cursor,path::Path};
use eframe::egui::ColorImage;

const MAX_TAG_FILE:u64=256*1024*1024;
const MAX_IMAGE:usize=8*1024*1024;
const MAX_ARTWORK_DIM:u32=512;

// Read container properties without loading picture data or modifying the file.
pub fn duration(path:&Path)->Option<std::time::Duration>{
    if std::fs::metadata(path).ok()?.len()>MAX_TAG_FILE{return None}
    let tagged=Probe::open(path).ok()?.options(ParseOptions::new().read_cover_art(false).read_properties(true)).guess_file_type().ok()?.read().ok()?;
    let d=tagged.properties().duration();
    (!d.is_zero()).then_some(d)
}
pub fn enrich(t:&mut Track){
    if std::fs::metadata(&t.path).map(|m|m.len()>MAX_TAG_FILE).unwrap_or(true){return}
    let Ok(probe)=Probe::open(&t.path) else{return};
    let Ok(probe)=probe.options(ParseOptions::new().read_cover_art(false).read_properties(false)).guess_file_type() else{return};
    let Ok(tagged)=probe.read() else{return};
    let Some(tag)=tagged.primary_tag().or_else(||tagged.first_tag()) else{return};

    // Manifest titles and artists are authoritative; local scans use tag text.
    if t.id==t.path.to_string_lossy().as_ref(){
        if let Some(v)=tag.title().filter(|v|!v.trim().is_empty()){
            t.title=v.chars().take(512).collect();
        }
    }
    if t.artist.is_empty(){
        if let Some(v)=tag.artist(){
            t.artist=v.chars().take(512).collect();
        }
    }
    if let Some(v)=tag.album(){
        t.album=v.chars().take(512).collect();
    }
    t.refresh_search();
}

fn decode(bytes:&[u8])->Option<ColorImage>{
    if bytes.len()>MAX_IMAGE{return None}

    let mut reader=image::ImageReader::new(Cursor::new(bytes))
        .with_guessed_format().ok()?;

    let mut limits=image::Limits::default();
    limits.max_image_width=Some(4096);
    limits.max_image_height=Some(4096);
    limits.max_alloc=Some(80*1024*1024);
    reader.limits(limits);

    let img=reader.decode().ok()?;

    // Downscale large artwork without upscaling smaller images.
    let img=if img.width()>MAX_ARTWORK_DIM || img.height()>MAX_ARTWORK_DIM{
        img.thumbnail(MAX_ARTWORK_DIM,MAX_ARTWORK_DIM)
    }else{
        img
    };

    let img=img.to_rgba8();

    Some(ColorImage::from_rgba_unmultiplied(
        [img.width() as usize,img.height() as usize],
        img.as_raw()
    ))
}

pub fn cover(path:&Path)->Option<ColorImage>{
    if std::fs::metadata(path).map(|m|m.len()<=MAX_TAG_FILE).unwrap_or(false){
        if let Ok(probe)=Probe::open(path){
            if let Ok(probe)=probe.options(ParseOptions::new().read_properties(false)).guess_file_type(){
                if let Ok(file)=probe.read(){
                    if let Some(tag)=file.primary_tag().or_else(||file.first_tag()){
                        for picture in tag.pictures(){
                            if let Some(img)=decode(picture.data()){
                                return Some(img)
                            }
                        }
                    }
                }
            }
        }
    }

    let dir=path.parent()?;

    for p in [
        path.with_extension("jpg"),
        path.with_extension("png"),
        dir.join("cover.jpg"),
        dir.join("folder.jpg"),
        dir.join("cover.png")
    ]{
        if std::fs::metadata(&p).map(|m|m.len()>MAX_IMAGE as u64).unwrap_or(true){
            continue
        }
        if let Ok(bytes)=std::fs::read(p){
            if let Some(img)=decode(&bytes){
                return Some(img)
            }
        }
    }
    None
}

#[cfg(test)]
mod tests{
    use super::*;

    fn generated_png(width:u32,height:u32)->Vec<u8>{
        let mut bytes=Cursor::new(Vec::new());
        image::DynamicImage::new_rgba8(width,height)
            .write_to(&mut bytes,image::ImageFormat::Png)
            .unwrap();
        bytes.into_inner()
    }

    #[test]
    fn bad_image_is_not_artwork(){
        assert!(decode(b"not an image").is_none());
    }

    #[test]
    fn generated_png_decodes(){
        let bytes=generated_png(16,8);
        assert_eq!(decode(&bytes).unwrap().size,[16,8]);
    }

    #[test]
    fn large_landscape_artwork_downscales(){
        let bytes=generated_png(1024,512);
        assert_eq!(decode(&bytes).unwrap().size,[512,256]);
    }

    #[test]
    fn large_portrait_artwork_downscales(){
        let bytes=generated_png(512,1024);
        assert_eq!(decode(&bytes).unwrap().size,[256,512]);
    }
}
