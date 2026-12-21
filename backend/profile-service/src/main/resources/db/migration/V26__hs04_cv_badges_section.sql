-- Thêm loại mục BADGES cho cv_sections (HS-04 CV)
DO $$
DECLARE
    constraint_name TEXT;
BEGIN
    SELECT conname INTO constraint_name
    FROM pg_constraint
    WHERE conrelid = 'cv_sections'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) ILIKE '%section_type%';

    IF constraint_name IS NOT NULL THEN
        EXECUTE 'ALTER TABLE cv_sections DROP CONSTRAINT ' || quote_ident(constraint_name);
    END IF;
END $$;

ALTER TABLE cv_sections DROP CONSTRAINT IF EXISTS cv_sections_section_type_check;
ALTER TABLE cv_sections
    ADD CONSTRAINT cv_sections_section_type_check
    CHECK (section_type IN ('SUMMARY','SKILLS','EDUCATION','PROJECTS','CERTIFICATES','INTERNSHIP','BADGES'));
